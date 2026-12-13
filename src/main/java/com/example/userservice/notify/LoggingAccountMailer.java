package com.example.userservice.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "user-service.mail", name = "sender", havingValue = "log", matchIfMissing = true)
class LoggingAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(LoggingAccountMailer.class);

    @Override
    public void sendVerificationLink(String to, String name, String link) {
        log.info("Verification link for {}: {}", to, link);
    }

    @Override
    public void sendPasswordResetLink(String to, String link) {
        log.info("Password reset link for {}: {}", to, link);
    }

    @Override
    public void sendLoginCode(String to, String code, long validMinutes) {
        log.info("Login code for {} is {}", to, code);
    }

    @Override
    public void sendEditInvite(String to, String inviterName, String storyTitle, String link) {
        log.info("Edit invite for {} from {} to '{}': {}", to, inviterName, storyTitle, link);
    }

    @Override
    public void sendAccessGranted(String to, String authorName, String storyTitle, String role, String link) {
        log.info("{} can now {} '{}' (added by {}): {}", to, role, storyTitle, authorName, link);
    }

    @Override
    public void sendEditRequest(String to, String requesterName, String requesterEmail, String storyTitle, String link) {
        log.info("Edit request to {} from {} <{}> for '{}': {}", to, requesterName, requesterEmail, storyTitle, link);
    }

    @Override
    public void sendEditRequestAnswered(String to, String storyTitle, boolean approved, String link) {
        log.info("Edit request by {} for '{}' was {}: {}", to, storyTitle, approved ? "approved" : "declined", link);
    }
}
