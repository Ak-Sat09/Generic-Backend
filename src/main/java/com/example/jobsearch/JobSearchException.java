package com.example.jobsearch;

import org.springframework.http.HttpStatus;

/** A refused or failed job-search action, with a message that is safe to show (never the key). */
public class JobSearchException extends RuntimeException {

    private final HttpStatus status;

    public JobSearchException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
