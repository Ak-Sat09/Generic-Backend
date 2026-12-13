package com.example.userservice.notify;

import com.example.userservice.common.UserServiceException;
import com.example.userservice.config.UserServiceProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "user-service.mail", name = "sender", havingValue = "smtp")
/** Sends the account and sharing emails, using the HTML designs in resources/email-templates. */
class SmtpAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpAccountMailer.class);
    private static final String SENDER_NAME = "Chronicle";

    private final JavaMailSender mailSender;
    private final String from;

    SmtpAccountMailer(JavaMailSender mailSender, UserServiceProperties properties) {
        if (!StringUtils.hasText(properties.mail().from())) {
            throw new IllegalStateException("user-service.mail.from (or spring.mail.username) must be set when the mail sender is smtp");
        }
        this.mailSender = mailSender;
        this.from = properties.mail().from();
    }

    @Override
    public void sendVerificationLink(String to, String name, String link) {
        String who = StringUtils.hasText(name) ? name.trim() : "there";
        send(to, "Confirm your email",
                "Hi " + who + ",\n\nConfirm your email by opening this link:\n" + link + "\n\nThe link works for 24 hours.",
                EmailTemplates.render("verify", Map.of("name", who, "link", link)));
    }

    @Override
    public void sendPasswordResetLink(String to, String link) {
        send(to, "Reset your password",
                "Someone asked to reset your password. Open this link to choose a new one:\n" + link
                        + "\n\nThe link works for 30 minutes. If it wasn't you, ignore this email.",
                EmailTemplates.render("reset", Map.of("link", link)));
    }

    @Override
    public void sendLoginCode(String to, String code, long validMinutes) {
        send(to, code + " is your login code",
                "Your login code is " + code + ". It expires in " + validMinutes + " minutes.",
                EmailTemplates.render("code", Map.of("code", code, "minutes", String.valueOf(validMinutes))));
    }

    @Override
    public void sendEditInvite(String to, String inviterName, String storyTitle, String link) {
        String who = StringUtils.hasText(inviterName) ? inviterName : "Someone";
        send(to, who + " invited you to edit \u201c" + storyTitle + "\u201d",
                who + " invited you to edit the story \"" + storyTitle + "\" on Chronicle.\n\nAccept or decline here:\n" + link
                        + "\n\nThe invite works for 7 days.",
                EmailTemplates.render("invite", Map.of("author", who, "story_title", storyTitle, "link", link)));
    }

    @Override
    public void sendAccessGranted(String to, String authorName, String storyTitle, String role, String link) {
        String who = StringUtils.hasText(authorName) ? authorName : "Someone";
        send(to, who + " shared \u201c" + storyTitle + "\u201d with you",
                who + " gave you access to " + role + " the story \"" + storyTitle + "\" on Chronicle.\n\nOpen it here:\n" + link,
                EmailTemplates.render("granted", Map.of("author", who, "story_title", storyTitle, "role", role, "link", link)));
    }

    @Override
    public void sendEditRequest(String to, String requesterName, String requesterEmail, String storyTitle, String link) {
        String who = StringUtils.hasText(requesterName) ? requesterName : "A reader";
        send(to, "Request to edit \u201c" + storyTitle + "\u201d",
                who + " (" + requesterEmail + ") asked to edit your story \"" + storyTitle + "\".\n\nApprove or decline here:\n" + link,
                EmailTemplates.render("request", Map.of("requester", who, "requester_email", requesterEmail,
                        "story_title", storyTitle, "link", link)));
    }

    @Override
    public void sendEditRequestAnswered(String to, String storyTitle, boolean approved, String link) {
        String result = approved ? "approved" : "declined";
        send(to, "Your request to edit \u201c" + storyTitle + "\u201d was " + result,
                "Your request to edit \"" + storyTitle + "\" was " + result + ".\n\n" + link,
                EmailTemplates.render(approved ? "approved" : "declined", Map.of("story_title", storyTitle, "link", link)));
    }

    private void send(String to, String subject, String text, String html) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from, SENDER_NAME);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
            mailSender.send(message);
        } catch (MailException | MessagingException | UnsupportedEncodingException e) {
            log.warn("Could not send '{}' email: {}", subject, e.getMessage());
            throw new UserServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Could not send the email right now, try again");
        }
    }
}
