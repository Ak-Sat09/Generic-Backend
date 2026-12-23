package com.example.jobsearch;

import java.util.Optional;

/** Persistence for saved jobs. */
interface JobStore {

    /** Saves the job only if its id is new. An existing job is never changed. @return true when saved */
    boolean insertIfAbsent(Job job);

    Page find(Filter filter, int page, int size);

    /** @return the updated job, or empty if no job has that id */
    Optional<Job> setStatus(String id, JobStatus status, java.time.Instant now);

    /**
     * @param city          part of the location, case-insensitive
     * @param maxExperience jobs that ask for at most this many years; jobs that don't say are included
     * @param hasEmail      true: only jobs with an email; false: only without; null: both
     */
    record Filter(JobStatus status, String city, Integer maxExperience, Boolean hasEmail) {
    }

    record Page(java.util.List<Job> jobs, long total) {
    }
}
