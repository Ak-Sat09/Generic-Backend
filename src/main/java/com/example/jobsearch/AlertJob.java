package com.example.jobsearch;

import java.time.Instant;

/**
 * One job read from an alert mail, before it becomes a {@link Job}. Any field but id, platform and link may be null.
 *
 * @param experience as written in the mail, e.g. "0-1 Yrs"
 * @param snippet    the short text some mails show under a job
 */
record AlertJob(String id, AlertPlatform platform, String link, String title, String companyName, String location,
                String experience, String salary, String snippet, Instant postedAt) {
}
