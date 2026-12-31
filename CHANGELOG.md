# Changelog

Version notes for the unified backend. The build file keeps `0.0.1-SNAPSHOT` because the deploy and the server use that jar name.

## 1.13.1 (2026-12-31)

- Clear image log lines: "Image upload link given to user 42: blogs/42/....jpg (150 KB, image/jpeg), works for 5 min", the reason when an upload is refused, and a one-line "the server has no AWS permission ..." instead of the long AWS error. Saving a story with a cover image is logged too.

## 1.13.0 (2026-12-31)

- Blog cover images in S3 (`chronicle-blog-images-ak`). `POST /blogs/images/upload-url` (logged in) gives a 5-minute link; the browser uploads the image straight to S3, so the file never passes through the server. Blogs have `coverImage` (the S3 key) and `coverImageUrl` (a 1-hour link to show it). JPG, PNG, WEBP or GIF, at most 2 MB.

## 1.12.0 (2026-12-28)

- Duplicate rule: a different job id on the same site is a different opening and is saved. The same company + title + city is skipped only when it came from another site within 30 days. LinkedIn alert jobs already saved by the job search (bare LinkedIn id) are not saved twice.

## 1.11.1 (2026-12-27)

- Blog posts are published as soon as they are pushed to `blog/queue`, instead of waiting for the 9:15 AM schedule (which GitHub often starts hours late). The schedule stays as a backup.

## 1.11.0 (2026-12-26)

- Blogs have a `category`: INTERVIEW_EXPERIENCE, BACKEND, CAREER, CLOUD or GENERAL (default; older posts count as GENERAL). `GET /blogs?category=...` filters, `GET /blogs/categories` lists them.
- The blog publisher reads an optional `Category:` line in post files.
- Daily interview experience posts: a scheduled writer follows `blog/interview-writer.md` every morning and adds one post to `blog/queue` before the 9:15 AM publish.

## 1.10.0 (2026-12-26)

- Job alerts also read companies' own careers alerts (first: Honeywell, from `job-alerts.company-senders`). These mails only list job titles, so jobs are saved with title, company, link, country IN and the mail's date; no city, experience or email.

## 1.9.1 (2026-12-25)

- Job alert mails are now also read from Gmail's Spam and Bin, not only All Mail. Still read only.

## 1.9.0 (2026-12-25)

- Job alert mails: every day at 7 AM India time, reads Hirist, Indeed, Glassdoor, LinkedIn and Naukri job alert mails from Gmail (last 26 hours) and saves each job in `jobs` with `platform` EMAIL_ALERT and `source` the platform name. Same rules as the job search: India only, never overwrites a saved job, skips the same company + title + city within 30 days. Hirist job pages are opened for the full description (at most 40 a run). No paid API, no limit on alerts.
- Jobs have a new `salary` field (as the platform shows it).
- `POST /api/jobs/alerts/run` reads the alert mails now.

## 1.8.0 (2026-12-25)

- Cold email: every day at 9 AM India time, emails the Java jobs saved in the last 24 hours that have an email. Template 1 for MATCH jobs, Template 2 (asks about junior roles) for CHECK and TOO_SENIOR. Same person at most once in 7 days; skips FAILED and RESPONDED contacts and accommodation/privacy inboxes. Each send is recorded in `email_contacts`, and the job gets `coldEmailedAt` and `coldEmailedTo`.
- Link tracking: the five links in the email go through `chronicle09.vercel.app/r/<token>`. Each click is saved in `email_link_clicks` (scanner clicks marked as bots). The contacts page shows which links a person opened.
- `POST /api/cold-email/run?dryRun=true` shows who would get an email without sending.

## 1.7.0 (2026-12-24)

- Job search: fresher and internship searches at 4 AM, India jobs only, fit (MATCH / CHECK / TOO_SENIOR) and javaJob, better experience reading (ignores company age), skips noreply/support/privacy emails, skips the same company + title + city within 30 days, list shows MATCH then CHECK and hides TOO_SENIOR, maintenance endpoints to update old jobs and remove non-India ones. Daily limit back to 6.

## 1.6.1 (2026-12-24)

- Job search runs at 8 AM India time instead of 4 AM.

## 1.6.0 (2026-12-23)

- Daily job search at 4 AM (OpenWeb Ninja JSearch): 6 searches, new jobs saved in job_search.jobs with experience and emails read from the text, duplicates skipped, 7 a day and 190 a month limit kept in MongoDB, admin-key endpoints to list jobs, change status and run one search.

## 1.5.2 (2026-12-23)

- Server logs to /var/log/chronicle-backend: all.log, info.log, error.log, daily zipped archive kept 7 days.

## 1.5.1 (2026-12-23)

- Contacts page: click a company to see and copy its email IDs (all, or without failed).

- Contacts page: click a number in the strip to list the emails behind it (copy all), or the companies.

- Contacts page: strip on top with the last 24 hours, 7 or 30 days: people emailed, delivered, failed, replied, companies.

## 1.5.0 (2026-12-22)

- Outreach: company search page and API with counts per status, Atlas Search with typo tolerance, filter and sort.
- Contacts: one set of failure fields; Sent backfill keeps bounced contacts FAILED; markSent never undoes a reply.

## 1.4.0 (2026-12-21)

- Outreach: marks contacts `FAILED` from "Mail Delivery Subsystem" reports (not found, blocked, other). One full mailbox scan, then nightly.
- New HTML designs for every email (account, sharing, edit requests, Buy Together login code).

## 1.3.0 (2026-12-13)

- Blog: delete a story (author only), commenter names, who liked, most-liked stories first.
- Blog: private posts, edit setting per post, editors and viewers on publish, request to edit with approve or decline.
- Blog: only the author and invited editors can edit.

## 1.2.0

- Deploy on every push to main, with health check and rollback.
- Health endpoint, checked 3 times a day. Daily blog publishing workflow.

## 1.1.0

- Central User Service: RS256 tokens, refresh tokens, email links, login codes, Google login.
