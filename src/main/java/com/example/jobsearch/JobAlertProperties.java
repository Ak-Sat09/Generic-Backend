package com.example.jobsearch;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code job-alerts:}. Gmail login is the same as the reply checker's (email-outreach.gmail).
 *
 * @param lookback      how far back each run reads mail (a bit over a day, so nothing falls between two runs)
 * @param pagesPerRun   most job pages opened per run (only for platforms whose pages can be read, now Hirist)
 * @param pagePause     wait between two page reads, to be polite to the site
 * @param companySenders companies whose own careers alerts are read too, e.g. Honeywell
 */
@ConfigurationProperties(prefix = "job-alerts")
public record JobAlertProperties(boolean enabled, String cron, String zone, Duration lookback,
                                 int pagesPerRun, Duration pageTimeout, Duration pagePause,
                                 java.util.List<CompanySender> companySenders) {

    public JobAlertProperties {
        cron = cron == null || cron.isBlank() ? "0 0 7 * * *" : cron;
        zone = zone == null || zone.isBlank() ? "Asia/Kolkata" : zone;
        lookback = lookback == null ? Duration.ofHours(26) : lookback;
        pagesPerRun = pagesPerRun < 0 ? 0 : pagesPerRun;
        pageTimeout = pageTimeout == null ? Duration.ofSeconds(10) : pageTimeout;
        pagePause = pagePause == null ? Duration.ofSeconds(1) : pagePause;
        companySenders = companySenders == null ? java.util.List.of()
                : companySenders.stream().filter(c -> c != null && c.sender() != null && !c.sender().isBlank()).toList();
    }

    /**
     * @param sender  part of the sender address, e.g. "honeywell.com"
     * @param company the name saved on the jobs, e.g. "Honeywell"
     */
    public record CompanySender(String sender, String company) {
        public CompanySender {
            sender = sender == null ? null : sender.trim().toLowerCase(java.util.Locale.ROOT);
            company = company == null || company.isBlank() ? sender : company.trim();
        }
    }

    /** The company whose careers alert this sender is, or null. */
    CompanySender companyFor(String from) {
        if (from == null) return null;
        String f = from.toLowerCase(java.util.Locale.ROOT);
        for (CompanySender c : companySenders) {
            if (f.contains(c.sender())) return c;
        }
        return null;
    }
}
