package com.example.emailoutreach;

import java.time.Instant;

/**
 * One failed delivery, read from a "Mail Delivery Subsystem" email.
 *
 * @param recipient the address we wrote to, lower case
 * @param kind      what went wrong, in plain terms
 * @param code      SMTP codes as written by the server, for example "550 5.4.1", or null if none was given
 * @param at        when the failure email arrived
 */
public record Bounce(String recipient, Kind kind, String code, Instant at) {

    public enum Kind {
        /** The address doesn't exist (5.1.x). Permanent. */
        NOT_FOUND(true),
        /** Their server refused our mail: spam filter, or only internal mail allowed (5.7.x, 5.4.1). Permanent. */
        BLOCKED(true),
        /** Some other permanent failure (5.x.x). */
        FAILED(true),
        /** Their inbox is full (x.2.2). Try again later. */
        MAILBOX_FULL(false),
        /** Delayed or server not answering (4.x.x). Gmail keeps retrying. */
        TEMPORARY(false);

        private final boolean permanent;

        Kind(boolean permanent) {
            this.permanent = permanent;
        }

        public boolean permanent() {
            return permanent;
        }
    }
}
