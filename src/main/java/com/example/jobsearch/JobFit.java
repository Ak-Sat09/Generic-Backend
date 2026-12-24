package com.example.jobsearch;

/** How well a job suits someone with less than a year of experience. {@code rank} orders the job list. */
public enum JobFit {
    /** Fresher, intern or 0-1 years. Shown first. */
    MATCH(0),
    /** Not clear from the text. Shown after MATCH. */
    CHECK(1),
    /** Asks for 2+ years or has a senior title. Hidden unless asked for. */
    TOO_SENIOR(2);

    private final int rank;

    JobFit(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }
}
