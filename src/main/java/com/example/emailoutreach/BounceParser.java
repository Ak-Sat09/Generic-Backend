package com.example.emailoutreach;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads who a failure email is about and why, from the X-Failed-Recipients header (Gmail adds it),
 * the machine-readable delivery-status part, or as a last resort the human text.
 */
final class BounceParser {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern FINAL_RECIPIENT = Pattern.compile("(?im)^\\s*(?:Final|Original)-Recipient:\\s*rfc822;\\s*<?([^>\\s]+)>?");
    private static final Pattern STATUS = Pattern.compile("(?im)^\\s*Status:\\s*([245]\\.\\d{1,3}\\.\\d{1,3})");
    /** "550 5.4.1", "550-5.1.1", "452 4.2.2" */
    private static final Pattern SMTP_CODE = Pattern.compile("\\b([245]\\d\\d)[ -]([245]\\.\\d{1,3}\\.\\d{1,3})\\b");
    private static final Pattern ENHANCED = Pattern.compile("\\b([245]\\.\\d{1,3}\\.\\d{1,3})\\b");
    private static final Pattern BASIC = Pattern.compile("\\b([45][0-5]\\d)\\b");
    /** "Your message to x@y.com has been blocked", "wasn't delivered to x@y.com" */
    private static final Pattern TEXT_RECIPIENT = Pattern.compile(
            "(?i)(?:message to|delivered to|delivery to|recipient|address)\\s*:?\\s*<?(" + EMAIL.pattern() + ")");

    private BounceParser() {
    }

    /** True for mail sent by a mail server about a delivery, not by a person. */
    static boolean isDeliveryReport(String from, String subject) {
        String local = from == null ? "" : from.substring(0, Math.max(0, from.indexOf('@'))).toLowerCase(Locale.ROOT);
        String s = subject == null ? "" : subject.toLowerCase(Locale.ROOT);
        return local.equals("mailer-daemon") || local.equals("postmaster")
                || s.startsWith("delivery status notification") || s.startsWith("undeliverable:")
                || s.startsWith("undelivered mail returned") || s.contains("delivery has failed")
                || s.contains("mail delivery failed");
    }

    /**
     * @param failedRecipients value of X-Failed-Recipients, or null
     * @param text             the report's own text and delivery-status part (not the copy of our mail)
     * @param ownAddress       our address, never reported as failed
     */
    static List<Bounce> parse(String failedRecipients, String subject, String text, Instant at, String ownAddress) {
        String body = text == null ? "" : text;
        Set<String> recipients = new LinkedHashSet<>();
        if (failedRecipients != null) {
            Matcher m = EMAIL.matcher(failedRecipients);
            while (m.find()) recipients.add(m.group().toLowerCase(Locale.ROOT));
        }
        if (recipients.isEmpty()) {
            Matcher m = FINAL_RECIPIENT.matcher(body);
            while (m.find()) recipients.add(m.group(1).toLowerCase(Locale.ROOT));
        }
        if (recipients.isEmpty()) {
            Matcher m = TEXT_RECIPIENT.matcher(body);
            while (m.find()) recipients.add(m.group(1).toLowerCase(Locale.ROOT));
        }
        recipients.remove(ownAddress);
        recipients.removeIf(r -> r.startsWith("mailer-daemon@") || r.startsWith("postmaster@"));
        if (recipients.isEmpty()) {
            return List.of();
        }

        String code = code(body);
        Bounce.Kind kind = classify(code, subject, body);
        List<Bounce> bounces = new ArrayList<>();
        recipients.forEach(r -> bounces.add(new Bounce(r, kind, code, at)));
        return bounces;
    }

    static String code(String body) {
        Matcher full = SMTP_CODE.matcher(body);
        if (full.find()) return full.group(1) + " " + full.group(2);
        Matcher status = STATUS.matcher(body);
        if (status.find()) return status.group(1);
        Matcher enhanced = ENHANCED.matcher(body);
        if (enhanced.find()) return enhanced.group(1);
        Matcher basic = BASIC.matcher(body);
        return basic.find() ? basic.group(1) : null;
    }

    static Bounce.Kind classify(String code, String subject, String body) {
        String text = ((subject == null ? "" : subject) + " " + body).toLowerCase(Locale.ROOT);
        String enhanced = code == null ? "" : code.substring(code.lastIndexOf(' ') + 1);

        if (text.contains("(delay)") || text.contains("delivery incomplete") || text.contains("will retry")
                || text.contains("will keep trying") || enhanced.startsWith("4.") && !enhanced.endsWith(".2.2")
                || code != null && code.startsWith("4") && !enhanced.contains(".")) {
            return enhanced.endsWith(".2.2") ? Bounce.Kind.MAILBOX_FULL : Bounce.Kind.TEMPORARY;
        }
        if (enhanced.endsWith(".2.2") || text.contains("mailbox full") || text.contains("mailbox is full")
                || text.contains("over quota") || text.contains("quota exceeded") || text.contains("out of storage")) {
            return Bounce.Kind.MAILBOX_FULL;
        }
        if (enhanced.startsWith("5.1.") || text.contains("address not found") || text.contains("does not exist")
                || text.contains("user unknown") || text.contains("no such user") || text.contains("recipient not found")
                || text.contains("couldn't be found") || text.contains("unknown user")) {
            return Bounce.Kind.NOT_FOUND;
        }
        if (enhanced.startsWith("5.7.") || enhanced.equals("5.4.1") || text.contains("blocked") || text.contains("access denied")
                || text.contains("spam") || text.contains("policy") || text.contains("not authorized")
                || text.contains("rejected")) {
            return Bounce.Kind.BLOCKED;
        }
        return Bounce.Kind.FAILED;
    }
}
