package com.example.jobsearch;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Persistence for saved jobs. */
interface JobStore {

    /** Saves the job only if its id is new. An existing job is never changed. @return true when saved */
    boolean insertIfAbsent(Job job);

    /** True when a job with this id is already saved. */
    boolean exists(String id);

    /**
     * True when a job with the same company + title + city came from another site (another {@code source}) at or
     * after {@code since}. The same site with a different job id is a different opening, so it does not count.
     */
    boolean existsSimilarFromOtherSourceSince(String dedupeKey, String source, Instant since);

    /** Saved jobs: MATCH first, then CHECK, then TOO_SENIOR, newest first within each. */
    Page find(Filter filter, int page, int size);

    /** @return the updated job, or empty if no job has that id */
    Optional<Job> setStatus(String id, JobStatus status, Instant now);

    /** Every saved job (for one-off maintenance). */
    List<Job> all();

    /** Writes experience, emails, fit, fitRank, javaJob and dedupeKey of a saved job; nothing else. */
    void updateDerived(Job job);

    long deleteByIds(List<String> ids);

    /** Java jobs saved at or after {@code since} that have an email and were not cold-emailed yet. */
    List<Job> coldEmailCandidates(Instant since);

    void markColdEmailed(String id, List<String> to, Instant at);

    /**
     * @param fits          only these fits (a job saved before fit existed counts as CHECK)
     * @param city          part of the location, case-insensitive
     * @param maxExperience jobs that ask for at most this many years; jobs that don't say are included
     * @param hasEmail      true: only jobs with an email; false: only without; null: both
     * @param javaJob       true: only Java jobs; false: only others; null: both
     */
    record Filter(JobStatus status, Set<JobFit> fits, String city, Integer maxExperience, Boolean hasEmail, Boolean javaJob) {
    }

    record Page(List<Job> jobs, long total) {
    }
}
