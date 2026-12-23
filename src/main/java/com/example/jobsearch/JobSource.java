package com.example.jobsearch;

import com.fasterxml.jackson.databind.JsonNode;

/** Where jobs come from. The real one calls JSearch; tests use a sample file. */
interface JobSource {

    /** One request. Returns the whole JSON response; jobs are under data.jobs. */
    JsonNode search(JobSearchProperties.Search search);

    /** False when the source cannot be called at all (for example, no API key), so no request is counted. */
    default boolean configured() {
        return true;
    }
}
