package com.example.jobsearch;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * One job, in {@code job_search.jobs}. {@code id} is JSearch's job_uid (or job_id when missing).
 * No {@code @Indexed} here: auto index creation runs on the main database, so the indexes for this
 * database are created by {@link MongoJobStore}.
 */
@Data
@NoArgsConstructor
@Document(collection = "jobs")
public class Job {

    public static final String PLATFORM_JSEARCH = "JSEARCH";
    /** Read from a job alert mail (Hirist, Indeed, Glassdoor, LinkedIn, Naukri); {@code source} says which. */
    public static final String PLATFORM_EMAIL_ALERT = "EMAIL_ALERT";

    @Id
    private String id;
    private String title;
    private String companyName;
    private String location;
    /** job_country, upper case ("IN"); null when JSearch did not say. */
    private String country;
    private String jobType;
    private Boolean remote;
    private String description;
    private String applyLink;
    /** As the platform shows it, e.g. "₹6L - ₹8L (Glassdoor Est.)"; null when not shown. */
    private String salary;
    private String source;
    private String platform;
    private Instant postedAt;
    /** From the job text; null when not written. */
    private Integer minExperience;
    /** From the job text; null when not written or open-ended ("3+ years"). */
    private Integer maxExperience;
    /** Email IDs found in the job text; empty when none. */
    private List<String> emails = new ArrayList<>();
    /** MATCH, CHECK or TOO_SENIOR, from experience and title. */
    private JobFit fit;
    /** {@link JobFit#rank()}, so the list can show MATCH, then CHECK, then TOO_SENIOR. */
    private Integer fitRank;
    /** True when the title or text has the word Java (JavaScript alone does not count). */
    private Boolean javaJob;
    /** company|title|city in lower case with single spaces; finds the same job posted again under a new id. */
    private String dedupeKey;
    private JobStatus status = JobStatus.NEW;
    /** When the cold email for this job went out; null until then. A job is emailed only once. */
    private Instant coldEmailedAt;
    /** Who that cold email went to. */
    private List<String> coldEmailedTo;
    private Instant savedAt;
    /** When you last changed the status; null until then. */
    private Instant statusChangedAt;
}
