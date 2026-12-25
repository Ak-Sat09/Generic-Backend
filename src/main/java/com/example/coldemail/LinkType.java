package com.example.coldemail;

/** The tracked links in a cold email. {@code prefix} starts every token, so the redirect still works if the server is down. */
public enum LinkType {
    CHRONICLE('c'),
    COUPON('p'),
    RESUME('r'),
    LINKEDIN('l'),
    GITHUB('g');

    private final char prefix;

    LinkType(char prefix) {
        this.prefix = prefix;
    }

    public char prefix() {
        return prefix;
    }

    String target(ColdEmailProperties.Links links) {
        return switch (this) {
            case CHRONICLE -> links.chronicle();
            case COUPON -> links.coupon();
            case RESUME -> links.resume();
            case LINKEDIN -> links.linkedin();
            case GITHUB -> links.github();
        };
    }
}
