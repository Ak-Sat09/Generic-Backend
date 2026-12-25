package com.example.coldemail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Sends from the same Gmail account as the rest of the app (spring.mail.*), so replies land in that inbox. */
@Component
class GmailMailOut implements MailOut {

    private final JavaMailSender mailSender;
    private final String username;
    private final ColdEmailProperties properties;

    GmailMailOut(JavaMailSender mailSender, @Value("${spring.mail.username:}") String username, ColdEmailProperties properties) {
        this.mailSender = mailSender;
        this.username = username;
        this.properties = properties;
    }

    @Override
    public String senderAddress() {
        return StringUtils.hasText(username) ? username : null;
    }

    @Override
    public void send(ColdEmailComposer.Email email) {
        if (senderAddress() == null) {
            throw new IllegalStateException("Gmail is not set up (spring.mail.username)");
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new InternetAddress(username, properties.senderName(), "UTF-8"));
            helper.setTo(email.to());
            helper.setReplyTo(username);
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            mailSender.send(message);
        } catch (Exception e) {
            throw new IllegalStateException("Could not send to " + email.to() + ": " + e.getMessage(), e);
        }
    }
}
