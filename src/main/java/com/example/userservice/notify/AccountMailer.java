package com.example.userservice.notify;

/**
 * Account emails. "log" prints them (development), "smtp" sends them through spring.mail.
 */
public interface AccountMailer {

    void sendVerificationLink(String to, String name, String link);

    void sendPasswordResetLink(String to, String link);

    void sendLoginCode(String to, String code, long validMinutes);

    void sendEditInvite(String to, String inviterName, String storyTitle, String link);

    /** role is "edit" or "read". */
    void sendAccessGranted(String to, String authorName, String storyTitle, String role, String link);

    void sendEditRequest(String to, String requesterName, String requesterEmail, String storyTitle, String link);

    void sendEditRequestAnswered(String to, String storyTitle, boolean approved, String link);
}
