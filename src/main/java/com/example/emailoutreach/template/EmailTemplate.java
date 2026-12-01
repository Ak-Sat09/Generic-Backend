package com.example.emailoutreach.template;

import java.time.Instant;

/**
 * One reusable email: subject, body and the PDF to attach. The PDF lives in S3; this only points to it.
 * Stored in {@code email_templates} in the outreach database.
 *
 * @param version goes up on every change, so each sent email can record exactly what it contained
 */
public record EmailTemplate(String id, String name, String subject, String body, Pdf pdf,
                            boolean active, int version, Instant createdAt, Instant updatedAt) {

    /**
     * @param key      path in the bucket, for example templates/{id}/v2-1a2b3c4d.pdf
     * @param fileName name the receiver sees on the attachment
     */
    public record Pdf(String bucket, String key, String fileName, long size) {
    }
}
