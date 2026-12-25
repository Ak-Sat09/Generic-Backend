package com.example.jobsearch;

import java.time.Instant;
import java.util.List;

/** Reads job alert mails. */
interface AlertMailbox {

    /** False when no Gmail login is set. */
    boolean configured();

    /** Mails received at or after {@code since} from any of {@code senders} (parts of the sender address). */
    List<AlertMail> alertsSince(Instant since, List<String> senders);

    record AlertMail(String from, String subject, Instant receivedAt, String html, String plain) {
    }
}
