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

    @Id
    private String id;
    private String title;
    private String companyName;
    private String location;
    private String jobType;
    private Boolean remote;
    private String description;
    private String applyLink;
    private String source;
    private String platform;
    private Instant postedAt;
    /** From the job text; null when not written. */
    private Integer minExperience;
    /** From the job text; null when not written or open-ended ("3+ years"). */
    private Integer maxExperience;
    /** Email IDs found in the job text; empty when none. */
    private List<String> emails = new ArrayList<>();
    private JobStatus status = JobStatus.NEW;
    private Instant savedAt;
    /** When you last changed the status; null until then. */
    private Instant statusChangedAt;
}
