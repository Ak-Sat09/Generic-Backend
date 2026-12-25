package com.example.coldemail;

import java.time.Instant;
import java.util.Optional;

/** Tracked links (email_links) and their clicks (email_link_clicks). */
interface LinkStore {

    void saveLink(TrackedLink link);

    Optional<TrackedLink> findLink(String token);

    void saveClick(LinkClick click);

    record TrackedLink(String token, String email, String companyName, String jobId, LinkType link, String target, Instant createdAt) {
    }

    record LinkClick(String token, String email, String companyName, String jobId, LinkType link, Instant clickedAt,
                     String userAgent, boolean suspectedBot) {
    }
}
