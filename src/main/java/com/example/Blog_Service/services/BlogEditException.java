package com.example.Blog_Service.services;

/**
 * Why an edit was refused. The controller turns each reason into an HTTP status.
 */
public class BlogEditException extends RuntimeException {

    public enum Reason { NOT_FOUND, NOT_AUTHOR, INVALID }

    private final Reason reason;

    public BlogEditException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
