package com.example.jobsearch;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/** What the cold email job may read and change in saved jobs. */
@Component
public class ColdEmailJobs {

    private final JobStore store;

    ColdEmailJobs(JobStore store) {
        this.store = store;
    }

    /** Java jobs saved at or after {@code since} that have an email and were not cold-emailed yet. */
    public List<Job> candidates(Instant since) {
        return store.coldEmailCandidates(since);
    }

    public void markEmailed(String jobId, List<String> to, Instant at) {
        store.markColdEmailed(jobId, to, at);
    }
}
