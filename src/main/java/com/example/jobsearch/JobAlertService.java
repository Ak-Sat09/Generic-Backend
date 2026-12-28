package com.example.jobsearch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads job alert mails from Gmail (Hirist, Indeed, Glassdoor, LinkedIn, Naukri) and saves each job in the same
 * {@code jobs} collection as the job search, with the same rules: India only, never overwrite a saved job, skip the
 * same company + title + city from another site within 30 days (the same site with another job id is saved). Uses no paid API. One bad mail or job never stops the run.
 */
@Service
public class JobAlertService {

    private static final Logger log = LoggerFactory.getLogger(JobAlertService.class);
    private static final int MAX_DESCRIPTION = 10_000;

    private final AlertMailbox mailbox;
    private final JobPageReader pages;
    private final JobStore store;
    private final JobAlertProperties properties;
    private final Clock clock;
    private final Sleeper sleeper;

    @org.springframework.beans.factory.annotation.Autowired
    JobAlertService(AlertMailbox mailbox, JobPageReader pages, JobStore store, JobAlertProperties properties) {
        this(mailbox, pages, store, properties, Clock.systemUTC(), Thread::sleep);
    }

    JobAlertService(AlertMailbox mailbox, JobPageReader pages, JobStore store, JobAlertProperties properties, Clock clock, Sleeper sleeper) {
        this.mailbox = mailbox;
        this.pages = pages;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    public synchronized Report run() {
        if (!mailbox.configured()) {
            return Report.failed("Gmail is not set up (BT_MAIL_USERNAME / BT_MAIL_PASSWORD)");
        }
        Instant now = clock.instant();
        List<String> senders = new ArrayList<>();
        for (AlertPlatform p : AlertPlatform.values()) senders.addAll(p.senders());
        for (JobAlertProperties.CompanySender c : properties.companySenders()) senders.add(c.sender());
        List<AlertMailbox.AlertMail> mails;
        try {
            mails = mailbox.alertsSince(now.minus(properties.lookback()), senders);
        } catch (RuntimeException e) {
            log.warn("Job alerts: {}", e.getMessage());
            return Report.failed("Could not read Gmail");
        }

        Map<String, PlatformCount> perPlatform = new LinkedHashMap<>();
        int found = 0;
        int saved = 0;
        int already = 0;
        int notIndia = 0;
        int pagesRead = 0;
        for (AlertMailbox.AlertMail mail : mails) {
            AlertPlatform platform = AlertPlatform.fromSender(mail.from());
            JobAlertProperties.CompanySender company = platform == null ? properties.companyFor(mail.from()) : null;
            if (platform == null && company == null) continue;
            if (company != null) platform = AlertPlatform.COMPANY;
            String countName = company != null ? company.company() : platform.displayName();
            List<AlertJob> jobs;
            try {
                jobs = company != null ? CompanyAlertParser.parse(company, mail.html(), mail.receivedAt())
                        : AlertMailParser.parse(platform, mail.html(), mail.plain(), mail.receivedAt());
            } catch (RuntimeException e) {
                log.warn("Job alerts: could not read a {} mail '{}': {}", platform.displayName(), mail.subject(), e.toString());
                continue;
            }
            PlatformCount count = perPlatform.computeIfAbsent(countName, k -> new PlatformCount());
            count.mails++;
            for (AlertJob alert : jobs) {
                found++;
                count.found++;
                try {
                    if (store.exists(alert.id()) || (platform == AlertPlatform.LINKEDIN && store.exists(alert.id().substring("linkedin-".length())))) {
                        already++;
                        continue;
                    }
                    JobPageReader.Details details = null;
                    if (platform == AlertPlatform.HIRIST && pagesRead < properties.pagesPerRun()) {
                        if (pagesRead > 0) pause();
                        pagesRead++;
                        details = pages.read(alert.link()).orElse(null);
                    }
                    Job job = toJob(alert, details, mail.receivedAt(), now);
                    if (!IndiaFilter.isIndia(job.getCountry(), job.getLocation())) {
                        notIndia++;
                        continue;
                    }
                    if (job.getDedupeKey() != null && store.existsSimilarFromOtherSourceSince(job.getDedupeKey(), job.getSource(), now.minus(JobSearchService.SAME_JOB_WINDOW))) {
                        already++;
                        continue;
                    }
                    if (store.insertIfAbsent(job)) {
                        saved++;
                        count.saved++;
                    } else {
                        already++;
                    }
                } catch (RuntimeException e) {
                    log.warn("Job alerts: could not save {} job {}: {}", platform.displayName(), alert.id(), e.toString());
                }
            }
        }
        Report report = new Report(mails.size(), found, saved, already, notIndia, pagesRead, perPlatform, null);
        log.info("Job alerts done: {} mails, {} jobs found, {} new, {} already saved, {} not in India, {} pages read, by platform {}",
                report.mails(), found, saved, already, notIndia, pagesRead, perPlatform);
        return report;
    }

    /** Builds the job; experience, emails, fit, javaJob and dedupeKey come from the same code as the job search. */
    static Job toJob(AlertJob alert, JobPageReader.Details details, Instant receivedAt, Instant now) {
        Job job = new Job();
        job.setId(alert.id());
        job.setTitle(alert.title());
        job.setCompanyName(alert.companyName());
        job.setLocation(alert.location());
        job.setCountry(alert.platform().indiaOnly() ? "IN" : null);
        job.setRemote(AlertMailParser.looksRemote(alert.location()) ? Boolean.TRUE : null);
        job.setApplyLink(alert.link());
        job.setSalary(alert.salary());
        job.setSource(alert.platform() == AlertPlatform.COMPANY ? alert.companyName() : alert.platform().displayName());
        job.setPlatform(Job.PLATFORM_EMAIL_ALERT);

        StringBuilder description = new StringBuilder();
        if (alert.experience() != null) description.append("Experience: ").append(alert.experience()).append('\n');
        if (alert.salary() != null) description.append("Salary: ").append(alert.salary()).append('\n');
        if (alert.snippet() != null) description.append(alert.snippet()).append('\n');
        if (details != null && details.description() != null) description.append('\n').append(details.description());
        String text = description.toString().trim();
        job.setDescription(text.isEmpty() ? null : text.length() > MAX_DESCRIPTION ? text.substring(0, MAX_DESCRIPTION) : text);

        Instant posted = alert.postedAt();
        if (posted == null && details != null) posted = details.postedAt();
        job.setPostedAt(posted == null ? receivedAt : posted);

        JobParser.enrich(job);
        job.setStatus(JobStatus.NEW);
        job.setSavedAt(now);
        return job;
    }

    private void pause() {
        try {
            sleeper.sleep(properties.pagePause().toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    public static final class PlatformCount {
        public int mails;
        public int found;
        public int saved;

        @Override
        public String toString() {
            return "{mails " + mails + ", found " + found + ", new " + saved + "}";
        }
    }

    /**
     * @param already   saved before (same id, or same company + title + city in the last 30 days)
     * @param pagesRead job pages opened for the full description
     * @param error     null when the run worked
     */
    public record Report(int mails, int found, int saved, int already, int notIndia, int pagesRead,
                         Map<String, PlatformCount> byPlatform, String error) {
        static Report failed(String error) {
            return new Report(0, 0, 0, 0, 0, 0, Map.of(), error);
        }
    }
}
