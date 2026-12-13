package com.example.emailoutreach;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class BounceParserTest {

    private static final Instant AT = Instant.parse("2026-12-08T05:16:40Z");
    private static final String ME = "anmolmehla4@gmail.com";

    @Test
    void airtelMessageBlockedIsBlocked() {
        String text = """
                Message blocked
                Your message to mukund.mj@airtel.com has been blocked. See technical details below for more information.
                The response from the remote server was:
                550 5.4.1 Recipient address rejected: Access denied. For more information see https://aka.ms/EXOSmtpErrors
                """;

        List<Bounce> bounces = BounceParser.parse("mukund.mj@airtel.com", "Delivery Status Notification (Failure)", text, AT, ME);

        assertThat(bounces).containsExactly(new Bounce("mukund.mj@airtel.com", Bounce.Kind.BLOCKED, "550 5.4.1", AT));
        assertThat(Bounce.Kind.BLOCKED.permanent()).isTrue();
    }

    @Test
    void addressNotFoundWithoutTheHeaderReadsTheText() {
        String text = """
                Address not found
                Your message wasn't delivered to hr.jobs@infosys.com because the address couldn't be found, or is unable to receive mail.
                The response from the remote server was:
                550 5.1.1 The email account that you tried to reach does not exist.
                """;

        List<Bounce> bounces = BounceParser.parse(null, "Delivery Status Notification (Failure)", text, AT, ME);

        assertThat(bounces).extracting(Bounce::recipient, Bounce::kind, Bounce::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("hr.jobs@infosys.com", Bounce.Kind.NOT_FOUND, "550 5.1.1"));
    }

    @Test
    void deliveryStatusPartGivesRecipientAndCode() {
        String text = """
                Reporting-MTA: dns; googlemail.com
                Final-Recipient: rfc822; careers@tcs.com
                Action: failed
                Status: 5.7.1
                Diagnostic-Code: smtp; 550 5.7.1 Message rejected as spam
                """;

        List<Bounce> bounces = BounceParser.parse(null, "Undeliverable: Application", text, AT, ME);

        assertThat(bounces).extracting(Bounce::recipient, Bounce::kind)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("careers@tcs.com", Bounce.Kind.BLOCKED));
    }

    @Test
    void delaysAndFullMailboxesAreTemporary() {
        assertThat(BounceParser.parse("a@x.com", "Delivery Status Notification (Delay)",
                "Delivery incomplete. 451 4.4.1 No answer from host. Gmail will retry for 46 more hours.", AT, ME))
                .extracting(Bounce::kind).containsExactly(Bounce.Kind.TEMPORARY);
        assertThat(BounceParser.parse("b@x.com", "Delivery Status Notification (Failure)",
                "552 5.2.2 The recipient's mailbox is full", AT, ME))
                .extracting(Bounce::kind).containsExactly(Bounce.Kind.MAILBOX_FULL);
        assertThat(Bounce.Kind.MAILBOX_FULL.permanent()).isFalse();
        assertThat(Bounce.Kind.TEMPORARY.permanent()).isFalse();
    }

    @Test
    void neverReportsOurOwnAddressOrTheMailServer() {
        assertThat(BounceParser.parse(ME + ", mailer-daemon@googlemail.com", "Delivery Status Notification (Failure)",
                "550 5.1.1", AT, ME)).isEmpty();
    }

    @Test
    void recognisesDeliveryReports() {
        assertThat(BounceParser.isDeliveryReport("mailer-daemon@googlemail.com", "anything")).isTrue();
        assertThat(BounceParser.isDeliveryReport("postmaster@outlook.com", "Undeliverable: Hi")).isTrue();
        assertThat(BounceParser.isDeliveryReport("rahul@airtel.com", "Re: Software Engineer")).isFalse();
    }

    @Test
    void reportTextSkipsTheAttachedCopyOfOurMail() throws Exception {
        MimeMessage report = new MimeMessage(Session.getInstance(new Properties()));
        MimeMultipart parts = new MimeMultipart("report");
        MimeBodyPart human = new MimeBodyPart();
        human.setText("Your message to mukund.mj@airtel.com has been blocked. 550 5.4.1 Access denied");
        MimeBodyPart original = new MimeBodyPart();
        original.setContent("To: someone.else@airtel.com\r\nSubject: Hi\r\n\r\nPlease forward to boss@airtel.com", "text/rfc822-headers");
        parts.addBodyPart(human);
        parts.addBodyPart(original);
        report.setContent(parts);
        report.saveChanges();

        String text = ReportText.of(report);

        assertThat(text).contains("mukund.mj@airtel.com").doesNotContain("someone.else").doesNotContain("boss@");
        assertThat(BounceParser.parse(null, "Delivery Status Notification (Failure)", text, AT, ME))
                .extracting(Bounce::recipient).containsExactly("mukund.mj@airtel.com");
    }
}
