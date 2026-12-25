package com.example.coldemail;

import com.example.emailoutreach.contact.ContactStatus;
import com.example.emailoutreach.contact.ContactStore;
import com.example.emailoutreach.contact.EmailContact;
import com.example.jobsearch.ColdEmailJobs;
import com.example.jobsearch.Job;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emails the people behind jobs saved in the last 24 hours. Rules:
 * Java jobs only; skips help inboxes; skips anyone FAILED or RESPONDED, or emailed in the last 7 days;
 * each person at most once per run; a job is emailed only once. Each email sent is recorded in
 * email_contacts (SENT, sentCount, lastSentAt) so the nightly check can mark replies and failures.
 */
@Service
public class ColdEmailService {

    private static final Logger log = LoggerFactory.getLogger(ColdEmailService.class);

    private final ColdEmailJobs jobs;
    private final ContactStore contacts;
    private final ColdEmailComposer composer;
    private final MailOut mail;
    private final ColdEmailProperties properties;
    private final Clock clock;
    private final Sleeper sleeper;

    @org.springframework.beans.factory.annotation.Autowired
    ColdEmailService(ColdEmailJobs jobs, ContactStore contacts, ColdEmailComposer composer, MailOut mail, ColdEmailProperties properties) {
        this(jobs, contacts, composer, mail, properties, Clock.systemUTC(), Thread::sleep);
    }

    ColdEmailService(ColdEmailJobs jobs, ContactStore contacts, ColdEmailComposer composer, MailOut mail,
                     ColdEmailProperties properties, Clock clock, Sleeper sleeper) {
        this.jobs = jobs;
        this.contacts = contacts;
        this.composer = composer;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /** @param dryRun true: work out who would get what, send nothing and change nothing */
    public synchronized Report run(boolean dryRun) {
        Instant now = clock.instant();
        String sender = mail.senderAddress();
        if (!dryRun && sender == null) {
            log.warn("Cold email skipped: Gmail is not set up");
            return new Report(dryRun, 0, List.of(new Entry(null, null, null, null, null, null, "SKIPPED", "Gmail is not set up")));
        }

        List<Job> candidates = new ArrayList<>(jobs.candidates(now.minus(properties.lookback())));
        candidates.sort(Comparator.comparing((Job j) -> j.getFitRank() == null ? 1 : j.getFitRank())
                .thenComparing(Job::getPostedAt, Comparator.nullsLast(Comparator.reverseOrder())));

        Set<String> allEmails = new LinkedHashSet<>();
        candidates.forEach(j -> allEmails.addAll(RecipientFilter.hiringEmails(j.getEmails(), j.getDescription())));
        Map<String, EmailContact> known = contacts.findByEmails(allEmails);

        List<Entry> entries = new ArrayList<>();
        Set<String> doneThisRun = new HashSet<>();
        int sent = 0;
        for (Job job : candidates) {
            List<String> sentForJob = new ArrayList<>();
            for (String email : job.getEmails()) {
                String e = email.toLowerCase();
                String skip = skipReason(job, e, known.get(e), doneThisRun, now);
                if (skip != null) {
                    entries.add(entry(job, e, null, null, "SKIPPED", skip));
                    continue;
                }
                ColdEmailComposer.Email out = composer.compose(job, e, sender, !dryRun);
                if (dryRun) {
                    entries.add(entry(job, e, out.template().name(), out.subject(), "WOULD_SEND", null));
                    doneThisRun.add(e);
                    continue;
                }
                if (sent > 0) pause();
                try {
                    mail.send(out);
                    contacts.markSent(e, job.getCompanyName(), clock.instant());
                    sentForJob.add(e);
                    doneThisRun.add(e);
                    sent++;
                    entries.add(entry(job, e, out.template().name(), out.subject(), "SENT", null));
                    log.info("Cold email sent to {} for '{}' at {} ({})", e, job.getTitle(), job.getCompanyName(), out.template());
                } catch (RuntimeException ex) {
                    entries.add(entry(job, e, out.template().name(), out.subject(), "FAILED", ex.getMessage()));
                    log.warn("Cold email to {} failed: {}", e, ex.getMessage());
                }
            }
            if (!dryRun && !sentForJob.isEmpty()) {
                jobs.markEmailed(job.getId(), sentForJob, clock.instant());
            }
        }
        log.info("Cold email run{}: {} jobs, {} sent, {} entries", dryRun ? " (dry run)" : "", candidates.size(), sent, entries.size());
        return new Report(dryRun, sent, entries);
    }

    private String skipReason(Job job, String email, EmailContact contact, Set<String> doneThisRun, Instant now) {
        if (RecipientFilter.isHelpInbox(email, job.getDescription() == null ? "" : job.getDescription().toLowerCase())) {
            return "help inbox (accommodation, disability or privacy)";
        }
        if (doneThisRun.contains(email)) return "already emailed in this run";
        if (contact != null) {
            if (contact.getStatus() == ContactStatus.FAILED) return "earlier email failed (" + contact.getFailReason() + ")";
            if (contact.getStatus() == ContactStatus.RESPONDED) return "already replied";
            if (contact.getLastSentAt() != null && contact.getLastSentAt().isAfter(now.minus(properties.samePersonGap()))) {
                return "emailed in the last " + properties.samePersonGap().toDays() + " days";
            }
        }
        return null;
    }

    private void pause() {
        try {
            sleeper.sleep(properties.pauseBetween().toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Entry entry(Job job, String email, String template, String subject, String status, String reason) {
        return new Entry(job.getId(), job.getCompanyName(), job.getTitle(), email, template, subject, status, reason);
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    /** @param status SENT, WOULD_SEND (dry run), SKIPPED or FAILED */
    public record Entry(String jobId, String companyName, String jobTitle, String email, String template, String subject,
                        String status, String reason) {
    }

    public record Report(boolean dryRun, int sent, List<Entry> entries) {
    }
}
