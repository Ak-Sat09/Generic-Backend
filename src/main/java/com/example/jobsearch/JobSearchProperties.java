package com.example.jobsearch;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Settings under {@code jobsearch:} in application.yaml. Searches and times live there so they can be
 * changed without touching code. The API key comes only from the OPENWEBNINJA_API_KEY environment variable.
 */
@ConfigurationProperties(prefix = "jobsearch")
public record JobSearchProperties(
        boolean enabled,
        String apiKey,
        String baseUrl,
        Duration timeout,
        String database,
        String adminKey,
        String zone,
        int dailyLimit,
        int monthlyLimit,
        Defaults defaults,
        List<Batch> batches) {

    public JobSearchProperties {
        baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.openwebninja.com/jsearch/search-v2" : baseUrl;
        timeout = timeout == null ? Duration.ofSeconds(60) : timeout;
        database = database == null || database.isBlank() ? "job_search" : database;
        zone = zone == null || zone.isBlank() ? "Asia/Kolkata" : zone;
        dailyLimit = dailyLimit <= 0 ? 7 : dailyLimit;
        monthlyLimit = monthlyLimit <= 0 ? 190 : monthlyLimit;
        defaults = defaults == null ? new Defaults(null, 0, null) : defaults;
        batches = batches == null ? List.of() : List.copyOf(batches);
    }

    /** Sent with every search. */
    public record Defaults(String country, int numPages, String datePosted) {
        public Defaults {
            country = country == null || country.isBlank() ? "in" : country;
            numPages = numPages <= 0 ? 1 : numPages;
            datePosted = datePosted == null || datePosted.isBlank() ? "today" : datePosted;
        }
    }

    /** A group of searches that run one after another at {@code cron} (6-field Spring cron, in {@link #zone}). */
    public record Batch(String name, String cron, List<Search> searches) {
        public Batch {
            searches = searches == null ? List.of() : List.copyOf(searches);
        }
    }

    /** One search. {@code workFromHome} true also sends work_from_home=true. */
    public record Search(String query, Boolean workFromHome) {
        public boolean remoteOnly() {
            return Boolean.TRUE.equals(workFromHome);
        }
    }
}
