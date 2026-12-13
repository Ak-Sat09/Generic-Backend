package com.example.Blog_Service.permissions;

import org.springframework.http.HttpStatus;

/** A refused permission action, with a message that is safe to show. */
public class PermissionException extends RuntimeException {

    private final HttpStatus status;

    public PermissionException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
