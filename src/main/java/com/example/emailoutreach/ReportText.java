package com.example.emailoutreach;

import jakarta.mail.BodyPart;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The readable text of a delivery report: its human text and the machine-readable delivery-status part.
 * The attached copy of our original mail is skipped, so addresses in it are never taken as failures.
 */
final class ReportText {

    private static final int MAX_CHARS = 64_000;

    private ReportText() {
    }

    static String of(Part part) throws MessagingException, IOException {
        StringBuilder out = new StringBuilder();
        collect(part, out);
        return out.length() > MAX_CHARS ? out.substring(0, MAX_CHARS) : out.toString();
    }

    private static void collect(Part part, StringBuilder out) throws MessagingException, IOException {
        if (out.length() > MAX_CHARS) return;
        if (part.isMimeType("message/rfc822") || part.isMimeType("text/rfc822-headers")) {
            return; // copy of what we sent
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multi = (Multipart) part.getContent();
            for (int i = 0; i < multi.getCount(); i++) {
                BodyPart child = multi.getBodyPart(i);
                collect(child, out);
            }
            return;
        }
        if (part.isMimeType("text/plain") || part.isMimeType("message/delivery-status")
                || part.isMimeType("message/global-delivery-status")) {
            out.append(asText(part.getContent())).append('\n');
        } else if (part.isMimeType("text/html")) {
            out.append(asText(part.getContent()).replaceAll("(?s)<style.*?</style>", " ").replaceAll("<[^>]+>", " ")
                    .replace("&nbsp;", " ").replace("&amp;", "&")).append('\n');
        }
    }

    private static String asText(Object content) throws IOException {
        if (content instanceof String s) return s;
        if (content instanceof InputStream in) {
            try (in) {
                return new String(in.readNBytes(MAX_CHARS), StandardCharsets.UTF_8);
            }
        }
        return String.valueOf(content);
    }
}
