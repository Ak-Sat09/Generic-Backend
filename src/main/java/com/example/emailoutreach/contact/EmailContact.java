package com.example.emailoutreach.contact;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One address we wrote to, in {@code email_outreach.email_contacts}.
 * No {@code @Indexed} here on purpose: auto index creation runs on the main database, and the
 * unique email index already exists in the outreach database.
 */
@Document(collection = "email_contacts")
public class EmailContact {

    @Id
    private String id;

    /** Always trimmed and lower case. Unique. */
    private String email;

    private String companyName;
    private ContactStatus status;
    private int sentCount;
    private Instant lastSentAt;
    /** Earliest reply found. */
    private Instant respondedAt;
    /** Only for FAILED: NOT_FOUND, BLOCKED or FAILED, from the delivery report. */
    private String failReason;
    /** Only for FAILED: SMTP code such as "550 5.4.1". */
    private String failCode;
    /** Only for FAILED: when the delivery report arrived. */
    private Instant failedAt;
    private Instant createdAt;
    private Instant updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }

    public ContactStatus getStatus() { return status; }
    public void setStatus(ContactStatus status) { this.status = status; }

    public int getSentCount() { return sentCount; }
    public void setSentCount(int sentCount) { this.sentCount = sentCount; }

    public Instant getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(Instant lastSentAt) { this.lastSentAt = lastSentAt; }

    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }

    public String getFailReason() { return failReason; }
    public void setFailReason(String failReason) { this.failReason = failReason; }

    public String getFailCode() { return failCode; }
    public void setFailCode(String failCode) { this.failCode = failCode; }

    public Instant getFailedAt() { return failedAt; }
    public void setFailedAt(Instant failedAt) { this.failedAt = failedAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
