package com.example.emailoutreach.contact;

/** Where an outreach contact stands. */
public enum ContactStatus {
    /** Mailed, no reply yet. */
    SENT,
    /** They (or someone at the company) replied. */
    RESPONDED,
    /** A delivery report said the mail could not be delivered (see failReason). */
    FAILED
}
