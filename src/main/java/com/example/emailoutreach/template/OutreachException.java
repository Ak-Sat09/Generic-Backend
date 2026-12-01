package com.example.emailoutreach.template;

import org.springframework.http.HttpStatus;

/** A failure with a message that is safe to show to the caller. */
public class OutreachException extends RuntimeException {

    private final HttpStatus status;

    public OutreachException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
