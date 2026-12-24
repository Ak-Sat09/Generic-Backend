package com.example.jobsearch;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Turns JSearch's JSON into {@link Job}s. Every API field may be missing or null. */
final class JobParser {

    private JobParser() {
    }

    /** The jobs under data.jobs; jobs without any id are skipped. */
    static List<Job> jobs(JsonNode response, Instant now) {
        List<Job> jobs = new ArrayList<>();
        JsonNode list = response == null ? null : response.path("data").path("jobs");
        if (list == null || !list.isArray()) return jobs;
        for (JsonNode node : list) {
            Job job = job(node, now);
            if (job != null) jobs.add(job);
        }
        return jobs;
    }

    static Job job(JsonNode n, Instant now) {
        String id = text(n, "job_uid");
        if (id == null) id = text(n, "job_id");
        if (id == null) return null;

        Job job = new Job();
        job.setId(id);
        job.setTitle(text(n, "job_title"));
        job.setCompanyName(text(n, "employer_name"));
        job.setLocation(text(n, "job_location"));
        String country = text(n, "job_country");
        job.setCountry(country == null ? null : country.toUpperCase(java.util.Locale.ROOT));
        job.setJobType(text(n, "job_employment_type"));
        JsonNode remote = n.get("job_is_remote");
        job.setRemote(remote == null || remote.isNull() ? null : remote.asBoolean());
        job.setDescription(text(n, "job_description"));
        job.setApplyLink(text(n, "job_apply_link"));
        job.setSource(text(n, "job_publisher"));
        job.setPlatform(Job.PLATFORM_JSEARCH);
        job.setPostedAt(instant(text(n, "job_posted_at_datetime_utc")));

        enrich(job);
        job.setStatus(JobStatus.NEW);
        job.setSavedAt(now);
        return job;
    }

    /**
     * Fills everything worked out from the job's own text: experience, emails, fit, javaJob and dedupeKey.
     * Also used to update jobs saved before these fields existed. Never touches status.
     */
    static void enrich(Job job) {
        ExperienceParser.Experience exp = ExperienceParser.parse(job.getTitle(), job.getDescription());
        job.setMinExperience(exp.min());
        job.setMaxExperience(exp.max());
        job.setEmails(EmailExtractor.find(job.getDescription()));
        JobFit fit = FitClassifier.fit(exp.min(), job.getTitle());
        job.setFit(fit);
        job.setFitRank(fit.rank());
        job.setJavaJob(FitClassifier.javaJob(job.getTitle(), job.getDescription()));
        job.setDedupeKey(dedupeKey(job.getCompanyName(), job.getTitle(), job.getLocation()));
    }

    /** "Acme  Tech|Java Developer|Noida, Uttar Pradesh" becomes "acme tech|java developer|noida"; null without company or title. */
    static String dedupeKey(String company, String title, String location) {
        String c = normal(company);
        String t = normal(title);
        if (c == null || t == null) return null;
        String city = location == null ? "" : location.split(",", 2)[0];
        String l = normal(city);
        return c + "|" + t + "|" + (l == null ? "" : l);
    }

    private static String normal(String value) {
        if (value == null) return null;
        String s = value.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) return null;
        String s = value.asText().trim();
        return s.isEmpty() ? null : s;
    }

    private static Instant instant(String value) {
        if (value == null) return null;
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
