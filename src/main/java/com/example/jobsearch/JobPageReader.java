package com.example.jobsearch;

import java.time.Instant;
import java.util.Optional;

/** Opens a job's page for its full text. */
interface JobPageReader {

    /** Empty when the page can't be read (blocked, slow, changed). Never throws. */
    Optional<Details> read(String url);

    record Details(String description, Instant postedAt) {
    }
}
