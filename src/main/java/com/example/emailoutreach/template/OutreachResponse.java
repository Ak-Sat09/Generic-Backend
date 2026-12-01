package com.example.emailoutreach.template;

/** {@code { success, message, data }}, the same shape as the User Service. */
public record OutreachResponse(boolean success, String message, Object data) {

    static OutreachResponse ok(String message, Object data) {
        return new OutreachResponse(true, message, data);
    }

    static OutreachResponse error(String message) {
        return new OutreachResponse(false, message, null);
    }
}
