package com.example.coldemail;

/** Sends one email. The real one uses Gmail; tests use a fake. */
interface MailOut {

    /** The address emails are sent from, or null when sending is not set up. */
    String senderAddress();

    void send(ColdEmailComposer.Email email);
}
