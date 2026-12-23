package com.example.emailoutreach.contact;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Persistence for email_contacts. All emails passed in must already be trimmed and lower case.
 */
public interface ContactStore {

    /**
     * What a batch of sent mail says about one address.
     *
     * @param count      messages sent to it in the batch
     * @param lastSentAt latest message date in the batch (nullable)
     */
    record SentAggregate(int count, Instant lastSentAt, String companyName) {
    }

    /** @param created contacts inserted; @param updated contacts that already existed */
    record BatchResult(int created, int updated) {
    }

    /**
     * One company and how many of its contacts are in each status.
     *
     * @param statuses count per status name, always holding every {@link ContactStatus} (0 when none)
     * @param score    search relevance, or null when not searching
     */
    record CompanyCounts(String companyName, long total, Map<String, Long> statuses, Double score) {

        long count(String status) {
            return statuses.getOrDefault(status, 0L);
        }
    }

    /**
     * What happened since a moment, for the strip on top of the contacts page.
     *
     * @param sent      contacts mailed since then (lastSentAt), each counted once
     * @param delivered of those, not FAILED
     * @param failed    of those, FAILED (known after the nightly check reads the failure emails)
     * @param replied   contacts whose first reply came since then
     * @param companies distinct companies among the contacts mailed since then
     */
    record Activity(long sent, long delivered, long failed, long replied, long companies) {
    }

    Activity activitySince(Instant since);

    /** Which contacts behind one number of the activity strip. */
    enum ActivityGroup { SENT, DELIVERED, FAILED, REPLIED }

    /** The contacts behind one number of {@link #activitySince}, newest first, at most {@code limit}. */
    List<EmailContact> contactsSince(Instant since, ActivityGroup group, int limit);

    /** Companies mailed since then, with how many people at each were mailed, most first. */
    record CompanyActivity(String companyName, long people) {
    }

    /** Everyone at one company (exact name, as stored), newest mailed first, at most {@code limit}. */
    List<EmailContact> contactsOfCompany(String companyName, int limit);

    List<CompanyActivity> companiesSince(Instant since, int limit);

    /** One query for all given emails; keys are the stored emails. */
    Map<String, EmailContact> findByEmails(Collection<String> emails);

    /** Contacts whose lastSentAt is at or after {@code since}. */
    long countSentSince(Instant since);

    /** Status counts for every company, or only for {@code companyNames} when given. */
    List<CompanyCounts> companyCounts(Collection<String> companyNames);

    /** Every distinct company name. */
    List<String> companyNames();

    /**
     * Company names matching {@code query} through Atlas Search (partial words and small typos),
     * each with its best relevance score.
     *
     * @throws RuntimeException when Atlas Search is not available or the index is missing
     */
    Map<String, Double> searchCompanyNames(String query, int limit);

    /** One more mail sent now. A contact that already replied stays RESPONDED. */
    void markSent(String email, String companyName, Instant now);

    /**
     * Backfill from the Sent folder, one bulk write: inserts missing contacts as SENT, always adds
     * {@code count} to sentCount and keeps the latest lastSentAt.
     */
    BatchResult applySentBatch(Map<String, SentAggregate> batch, Instant now);

    /**
     * Marks existing contacts RESPONDED with respondedAt = earliest of the stored value and the given date.
     * Unknown emails are ignored (never created).
     *
     * @return number of known contacts matched
     */
    int markReplies(Map<String, Instant> repliedAtByEmail, Instant now);
}
