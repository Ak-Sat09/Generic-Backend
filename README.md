# Unified Backend

What changed in each version: see [CHANGELOG.md](CHANGELOG.md).

This is the single Spring Boot backend for all the apps. Each one is built as a separate service, then deployed together on one AWS EC2 instance to keep hosting costs low. It combines:

| Module | Package | Paths |
|---|---|---|
| Users: one login for every app | `com.example.userservice` | `/api/users`, `/.well-known/jwks.json` |
| Blog: blogs, comments, likes, live editing | `com.example.Blog_Service` | `/blogs`, `/comments`, `/likes`, `/share`, WebSocket `/ws` |
| Coupons: seller and admin workflows, chat | `com.example.CouponVoucherService` | `/api/seller`, `/api/coupons`, `/api/coupon-requests`, `/api/chats`, `/api/admin` |
| Buy Together: car buyers forming groups | `com.buytogether` | everything under `/buy-together` |
| Email outreach: nightly reply tracking | `com.example.emailoutreach` | no endpoints, a scheduled job |

## User Service

The one place for accounts and login. The other modules never create tokens; they only ask `AccessTokenVerifier` which user a token belongs to.

**Endpoints** (all answer `{ success, message, data }`):

| Method | Path | Body | Returns |
|---|---|---|---|
| POST | `/api/users/register` | `name`, `email`, `password` (8 to 72 characters) | new user id |
| POST | `/api/users/auth/login` | `email`, `password` | access token (15 min), refresh token (7 days), user |
| POST | `/api/users/auth/refresh` | `refreshToken` | a new access token and a new refresh token |
| POST | `/api/users/auth/logout` | `refreshToken` | ends this login |
| POST | `/api/users/auth/logout-all` | header `Authorization: Bearer <access token>` | ends every login of the user |
| GET | `/api/users/me` | header `Authorization: Bearer <access token>` | the user |
| GET | `/.well-known/jwks.json` | | the public key for checking access tokens |
| GET | `/api/users/auth/options` | | which login options are on (`google`, `otp`) |
| POST | `/api/users/auth/verify-email/send` | header `Authorization`, optional `appUrl` | emails a confirm-email link (also sent after register) |
| POST | `/api/users/auth/verify-email/confirm` | `token` | marks the email confirmed |
| POST | `/api/users/auth/password/forgot` | `email`, optional `appUrl` | emails a reset link; same answer whether or not the email exists |
| POST | `/api/users/auth/password/reset` | `token`, `password` | sets the new password, unlocks and logs out everywhere |
| POST | `/api/users/auth/otp/send` | `channel` (`phone` or `email`), `destination` | sends a 6 digit code |
| POST | `/api/users/auth/otp/verify` | `channel`, `destination`, `code`, optional `name` | logs in, creating the account on first use |
| POST | `/api/users/auth/google` | `credential` (ID token from the Google button) | logs in, creating the account on first use |
| POST | `/api/users/login` | `email`, `password` | **old login**, kept until the blog and coupon frontends move: a 24 hour HS256 token in `data` |

**How it works:**

- **Access tokens** are RS256 JWTs. Only the User Service has the private key; anyone can check a token with the public key from `/.well-known/jwks.json`. They keep the numeric `userId` claim that blogs and coupons already use.
- **Refresh tokens** are random strings. Only their SHA-256 hash is stored, in `refresh_tokens`, and MongoDB deletes them when they expire. Each refresh returns a new token and retires the old one. If a retired token is used again, it was copied, so that whole login is ended.
- **Lockout.** 5 wrong passwords lock the account for 15 minutes, on the old and the new login. An unknown email and a wrong password get the same answer.
- **User ids** stay numbers. They come from an atomic counter in the `counters` collection, which starts above the largest existing id.
- **Blog and Coupon** accept both the new access token and the old token, through the same `AccessTokenVerifier`.
- **Email links.** Confirm-email (24 hours) and reset-password (30 minutes) links are one-time; only their hash is stored, in `account_tokens`. A link only ever points to a frontend in `USER_LINK_ORIGINS`, so nobody can make the email send people to another site. One email of each kind per account per minute.
- **One-time codes.** 6 digits, 5 minutes, 60 seconds between sends, 5 wrong tries, kept in memory as hashes. SMS go through Twilio with a daily cap (`USER_SMS_DAILY_LIMIT`, default 100) so a flood of requests can't run up the bill. When the cap is reached, email codes and Google still work.
- **One account per person.** Email codes and Google find the account by email, phone codes by phone. The first login creates a passwordless account. Email and phone are each unique only when set (partial indexes), so phone-only and email-only accounts can both exist.
- **CORS.** Only origins in `CORS_ALLOWED_ORIGIN_PATTERNS` (default: localhost and `*.vercel.app`) may call the user, blog and coupon APIs.

**Signing key.** The app does not start without one. Create it once and keep it only on the server:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -outform DER | base64 -w0
```

Put the output in `USER_JWT_PRIVATE_KEY`. For a quick local run without a key, set `USER_JWT_GENERATE_IF_MISSING=true`; tokens then stop working after each restart.

## Buy Together module

The `com.buytogether` package is the same code as the standalone [buy-together](https://github.com/Ak-Sat09/buy-together) repository. To update it, copy that repository's `src/main/java/com/buytogether` over this one, leaving out `BuyTogetherApplication.java`.

How it fits in without affecting the other modules:

- **Its own URL prefix.** `buy-together.api-prefix: /buy-together` serves `/api/groups` as `/buy-together/api/groups`.
- **Security limited to its paths.** It uses Spring Security with phone OTP login and its own JWT. The security chain only matches `/buy-together/**`, so the blog, coupon and user endpoints work exactly as before.
- **Separate settings.** Everything is under `buy-together:` in `application.yaml`, with its own JWT secret (`BT_JWT_SECRET`).
- **Its own error format.** Its error handler only covers `com.buytogether`, so Buy Together errors keep their `problem+json` format, and the coupon error handler is unchanged.
- **Copied without its main class.** When syncing code from the `buy-together` repo, copy `src/main/java/com/buytogether` but leave out `BuyTogetherApplication.java`. A second main class stops the jar from being built.
- **Separate collections.** Data lives in the same MongoDB database, in collections that all start with `bt_`: `bt_users`, `bt_groups`, `bt_group_members`, `bt_group_messages` and `bt_group_reports`. The prefix keeps them clear of older collections. For example, an existing `users` collection has a unique email index that Buy Together's phone-only users would break.

Frontend: [buy-together-frontend](https://github.com/Ak-Sat09/buy-together-frontend). Point its `VITE_API_URL` at `https://<this server>/buy-together`.

## Email outreach module

Tracks replies to job-application emails. The contact list (`email_contacts`) was filled once by a backfill that ran locally. This module only adds the nightly job that keeps reply status up to date.

**What the job does, every night at 2 AM (Asia/Kolkata):**

1. Connects to Gmail over IMAP, read-only. Normal mail is read by headers only (failure reports are the one exception, see below), and nothing in the mailbox changes.
2. Reads **All Mail** and **Bin** from the last successful run (the last 24 hours on the first run). All Mail includes the inbox and archived mail. Folders are found by their IMAP special-use flag, so a Gmail account in any language works ("Bin" or "Trash").
3. Ignores your own mail, bounces (`mailer-daemon`, `no-reply`) and automatic replies (out-of-office, detected through `Auto-Submitted`, `X-Autoreply` and `Precedence` headers, plus common subjects).
4. A reply from a known contact marks them `RESPONDED`, with `respondedAt` set to the first reply. If someone else at the company answers (for example, you wrote to `hr@tcs.com` and `priya@tcs.com` replied), the `In-Reply-To` header leads back to your original mail, and the person you wrote to is marked.
5. Saves the result in `sync_state` (`_id: "reply-sync"`: `lastSuccessAt`, `lastScanned`, `lastMarked`, `lastError`). If a night is missed, the next run starts from the last success, so nothing is skipped.

Other details:

**Failed emails (bounces).** The same nightly job also reads "Mail Delivery Subsystem" reports:

- **One time:** the first run after this update scans the **whole mailbox** for failure reports, then saves `allTimeDoneAt` in `sync_state` `bounce-scan` so it never repeats. After that, each night reads only new reports.
- **Who failed:** from the `X-Failed-Recipients` header, else the report's delivery-status part, else its text. The attached copy of our own mail is ignored.
- **Permanent failures** set the contact's `status` to `FAILED` with `failReason`, `failCode` and `failedAt`:
  - `NOT_FOUND`: the address doesn't exist (`550 5.1.1`).
  - `BLOCKED`: their server refused our mail, either a spam filter or only internal mail allowed (`550 5.4.1`, `5.7.x`).
  - `FAILED`: any other permanent failure (`5.x.x`).
- **Temporary problems** (`MAILBOX_FULL`, or `TEMPORARY` for delays and `4.x.x`) only save `lastDeliveryProblem`. The status stays the same so the contact can be tried again.
- A contact that already `RESPONDED` is never changed. If someone who FAILED later replies, they become `RESPONDED`.
- Only failure reports have their text read. All other mail is still read by headers only.

- **Data.** It uses its own database (`email_outreach`, the same Atlas cluster), not `coupon_voucher`. It never creates contacts, and it never changes a contact that is already `RESPONDED`.
- **Waits for the backfill.** It skips the run while `sync_state` `backfill` is `RUNNING`.
- **Schedule.** `email-outreach.reply-sync.enabled` and `cron` are set in `application.yaml` (on, 2 AM). If no Gmail credentials are set, the job logs an error and does nothing.

### Company search (contacts)

A page and an API that show every company you wrote to and how many contacts are in each status (SENT, RESPONDED, FAILED).

- **Page:** `https://chronicle-blogs.duckdns.org/contacts`. It asks for the outreach admin key once and can remember it on that device. It has search, filter chips by status, and sort (most replies, most failed, most emails, A–Z).
- **Strip on top:** for the last 24 hours (or 7 or 30 days): people emailed, delivered, failed, replied and companies. Failed emails are found by the 2 AM check, so today's failures show up the next morning. API: `GET /api/contacts/activity?hours=24` (1 to 720) with the same `X-Admin-Key`.
- **Click a number in the strip** to see who it is: email, company, status, date and failure reason, with a Copy emails button. Clicking Companies lists companies with how many people were emailed; clicking one shows it in the table. API: `GET /api/contacts/activity/list?hours=24&type=sent|delivered|failed|replied|companies` (at most 500 rows, newest first).
- **Click a company** in the table to see everyone you emailed there (email, status, when, failure reason), with **Copy all emails**, **Copy without failed**, and Copy for each email. API: `GET /api/contacts/company?name=Wipro` (exact name, at most 500, newest first).
- **API:** `GET /api/contacts/companies?q=airtel&status=FAILED,RESPONDED&sort=failed` with the header `X-Admin-Key: <EMAIL_OUTREACH_ADMIN_KEY>`.
  - `q`: company name. Partial words and small typos are fine (`air` finds Airtel, `airtle` finds Airtel).
  - `status`: only companies with at least one contact in these statuses.
  - `sort`: `relevance` (default when searching), `name` (default otherwise), `total`, `sent`, `responded` or `failed`.
  - Response: `{ query, search, count, totals: {SENT, RESPONDED, FAILED}, companies: [{ companyName, total, statuses: {...}, score }] }`.
  - With no key configured on the server, the API answers 503. With a wrong key, 401.
- **Search:** Atlas Search when its index exists (`search: "atlas"`). Otherwise it uses a simple match on the server with the same typo tolerance (`search: "simple"`).

**One-time setup: Atlas Search index.** In MongoDB Atlas, go to your cluster, then **Atlas Search**, then **Create Search Index** and choose **JSON Editor**. Pick database `email_outreach`, collection `email_contacts`, name the index `company_search`, and paste:

```json
{
  "mappings": {
    "dynamic": false,
    "fields": {
      "companyName": [
        { "type": "string" },
        { "type": "autocomplete", "tokenization": "edgeGram", "minGrams": 2, "maxGrams": 15, "foldDiacritics": true }
      ]
    }
  }
}
```

**Contact store** (`contact/MongoContactStore`): `markSent` adds 1 to `sentCount` and never turns a RESPONDED contact back to SENT. The Sent-folder backfill (`applySentBatch`) no longer clears a FAILED that came from a delivery report (`failedAt` set). Failure fields are `failReason`, `failCode` and `failedAt` everywhere.

### Email templates (master list)

`email_templates` (in `email_outreach`) keeps reusable emails: name, subject, body and the PDF to attach. The PDF itself lives in a **private S3 bucket**; the template only stores its bucket, key, file name and size. Every change raises `version`, and a new PDF always gets a new key (`templates/{id}/v{version}-xxxx.pdf`), so older files are never overwritten.

There are two ways to add a PDF:

- **Through the API.** Upload it in the request, and the server stores it in S3.
- **By hand.** Upload it in the S3 console, then pass its path as `pdfKey`. The server checks that the file exists, is a real PDF (`%PDF-` header) and is at most 10 MB.

All endpoints need the header `X-Admin-Key: <EMAIL_OUTREACH_ADMIN_KEY>`. They are off while the key or bucket is not set.

| Method | Path | Body |
|---|---|---|
| POST | `/api/outreach/templates` | multipart: `name`, `subject`, `body`, `pdf` (file) |
| POST | `/api/outreach/templates` | JSON: `name`, `subject`, `body`, `pdfKey`, optional `fileName` |
| PUT | `/api/outreach/templates/{id}` | multipart, all optional: `name`, `subject`, `body`, `pdf` or `pdfKey`, `fileName` |
| GET | `/api/outreach/templates` | list, newest first |
| GET | `/api/outreach/templates/{id}` | one template |
| GET | `/api/outreach/templates/{id}/pdf` | a link to the PDF that works for 5 minutes |
| DELETE | `/api/outreach/templates/{id}` | turn off (nothing is deleted) |
| POST | `/api/outreach/templates/{id}/activate` | turn back on |

The server reaches S3 with the EC2 instance's IAM role, so no AWS keys are configured anywhere. Locally, the AWS CLI profile or the `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` environment variables are used.

## Deploy

Every push to `main` goes live on its own (`.github/workflows/deploy.yml`):

1. GitHub builds the jar with tests skipped, so Maven never runs on the 1 GB server.
2. The jar is copied to EC2 over SSH and replaces `target/unified-backend-0.0.1-SNAPSHOT.jar`. The old jar is kept as `~/deploy/app-previous.jar`.
3. `chronicle-backend` restarts, and the workflow waits up to 2 minutes for `/health/live` to answer.
4. If it doesn't answer, the previous jar is put back and the run fails, so GitHub sends an email.

It can also be started by hand from **Actions → Deploy → Run workflow**. The tests still run separately in `ci.yml`; they don't block a deploy.

**One-time setup:**

- **Deploy key.** On the server, as `ec2-user`: `ssh-keygen -t ed25519 -f ~/.ssh/github_deploy -N ""`, then append `github_deploy.pub` to `~/.ssh/authorized_keys`.
- **GitHub secrets** (Settings → Secrets and variables → Actions): `EC2_HOST` (`chronicle-blogs.duckdns.org`), `EC2_USER` (`ec2-user`) and `EC2_SSH_KEY` (the private key).
- **Security group.** Port 22 must accept GitHub's runners (for example `0.0.0.0/0`, key-only login).

Without the secrets, the deploy run is skipped with a warning. Server settings stay in the systemd drop-ins in `/etc/systemd/system/chronicle-backend.service.d/`; a deploy only changes the jar.

## Blog editing

`PUT /blogs/{id}` (title, content) needs `Authorization: Bearer <token>`, and only the story's author may save (401 without login, 403 for anyone else, 404 if missing). The saved story is pushed to `/topic/blog/{id}` for live readers. The older WebSocket edit (`/app/edit-blog`) follows the same rule: it needs the author's token in the message, or the edit is dropped.

## Daily job search (package `jobsearch`)

Every day at **4 AM India time** the app runs 6 job searches for someone with less than a year of experience, and saves new **India** jobs in MongoDB.

- **Searches** (in `application.yaml` under `jobsearch.batches`, each with `country=in`, `num_pages=1`, `date_posted=today`): java fresher in Noida, Gurgaon and New Delhi; java developer fresher (work from home); java internship in Noida and Gurgaon.
- **API key:** only from the `OPENWEBNINJA_API_KEY` environment variable, sent in the `x-api-key` header. It never appears in code, logs or error messages. Without it, searches are skipped and no request is counted.
- **Request limit (free plan is 200 a month):** at most **6 a day** and **190 a month**, counted in `job_search.request_usage` **before** each call (failed calls count too, no retries, restarts don't reset it). A search by hand uses one of the 6. If one search fails, the next one still runs.
- **India only:** a job is skipped when `job_country` is not `IN`. When there is no country, the location text decides (an Indian city or state keeps it; another country or a US state code like "Chicago, IL" skips it). When unsure, the job is kept.
- **Storage:** database `job_search`, collection `jobs`, `_id` = `job_uid` (or `job_id`). Fields: title, companyName, location, country, jobType, remote (null when JSearch doesn't say), description, applyLink, source, platform (`JSEARCH`), postedAt, minExperience, maxExperience, emails, fit, fitRank, javaJob, dedupeKey, status (`NEW` / `APPLIED` / `REJECTED`), savedAt, statusChangedAt.
- **Duplicates:** skipped when the id is already saved, or when the same company + title + city came from another site (`source`) in the last 30 days (capitals and extra spaces ignored; city is the part of the location before the first comma). The same site with a different job id is a different opening and is saved. A saved job is never overwritten, so its status stays.
- **Experience:** "0-1 year" gives 0 to 1; "3+ years", "more than 3 years", "minimum 3 years", "at least 3 years" give 3 and up; "fresher" gives 0 to 0; nothing gives null. A company's age ("57 years of profitability", "for over 25 years", "since 1998") and numbers above 15 are ignored, and salaries like "3-5 LPA" never count.
- **Fit** (checked in this order, whole words only, so "international" is not "intern"):
  - `TOO_SENIOR`: asks for 2+ years, or the title has Senior, Sr, Lead, Manager, Architect or Principal.
  - `MATCH`: asks for 0 or 1 year, or the title has fresher, intern, internship, trainee or graduate.
  - `CHECK`: everything else.
- **javaJob:** true when the title or text has the word Java ("JavaScript" alone does not count).
- **Emails:** every email ID in the job text, lower case, no duplicates. Skips file names like `logo@2x.png`, placeholder domains, and addresses with accommodation, privacy, noreply, no-reply, support or abuse.

**Endpoints** (header `X-Admin-Key`, the same key as `/contacts`; `JOBSEARCH_ADMIN_KEY` can set a different one):

| Method | Path | What |
|---|---|---|
| GET | `/api/jobs?status=NEW&fit=MATCH&javaJob=true&city=noida&maxExperience=1&hasEmail=true&page=0&size=20` | saved jobs: MATCH first, then CHECK, newest first. TOO_SENIOR is hidden unless `fit=TOO_SENIOR` or `includeSenior=true`. `maxExperience` keeps jobs that ask for at most that many years, plus jobs that don't say. `size` is at most 100. |
| PATCH | `/api/jobs/{id}/status` | body `{"status":"APPLIED"}` |
| POST | `/api/jobs/search/run` | body `{"query":"java developer in noida","workFromHome":false}`. Runs one search now; uses 1 request and follows the limits. |
| GET | `/api/jobs/usage` | requests used today and this month |
| POST | `/api/jobs/maintenance/recompute` | updates experience, emails, fit and javaJob on saved jobs from their saved text. No API requests, status never changes. |
| GET | `/api/jobs/maintenance/non-india` | saved jobs outside India (by country, or by location for jobs saved before the country was stored) |
| DELETE | `/api/jobs/maintenance/non-india?confirm=true` | deletes exactly the jobs the GET lists |

**Server setup:**

```bash
printf '[Service]\nEnvironment="OPENWEBNINJA_API_KEY=PASTE_KEY_HERE"\n' | sudo tee /etc/systemd/system/chronicle-backend.service.d/jobsearch.conf >/dev/null
sudo chmod 600 /etc/systemd/system/chronicle-backend.service.d/jobsearch.conf
sudo systemctl daemon-reload && sudo systemctl restart chronicle-backend
```

To turn the daily run off without a deploy, add `Environment="JOBSEARCH_ENABLED=false"`.

## Blog cover images (S3)

- **Upload flow:** (1) the logged-in writer calls `POST /blogs/images/upload-url` with `{"contentType":"image/jpeg","size":123456}`; (2) the backend answers `uploadUrl`, `key`, `contentType`, `expiresAt`; (3) the browser `PUT`s the file straight to `uploadUrl` with that `Content-Type` (the file never passes through the server); (4) the blog is created or edited with `coverImage` = `key`.
- **Rules:** JPG, PNG, WEBP or GIF, at most 2 MB; the link works for 5 minutes, for that one file, size and type. A user can only attach their own upload (`blogs/<userId>/...`).
- **Showing:** every blog response has `coverImageUrl`, a 1-hour link to the image. The bucket stays private.
- **Editing:** `PUT /blogs/{id}` takes `coverImage`: leave it out to keep the image, `""` to remove it, a new key to replace it.
- **Server setup:** bucket `chronicle-blog-images-ak` (eu-north-1, private, CORS for chronicle09.vercel.app and localhost:5173). AWS permission: the EC2 instance's IAM role, or `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` in a systemd drop-in. Without permission, the upload link answers 503 and blogs simply have no image link.

## Blog categories and daily interview posts

- Each blog has a `category`: `INTERVIEW_EXPERIENCE`, `BACKEND`, `CAREER`, `CLOUD` or `GENERAL` (default; older posts count as GENERAL). Send it as `category` when creating a blog.
- `GET /blogs?category=INTERVIEW_EXPERIENCE` shows one category; `GET /blogs/categories` lists them.
- Every morning a Claude scheduled task follows `blog/interview-writer.md`: it reads public Medium and Reddit feeds, picks one real interview experience (Java backend, 0–1 years first), rewrites it in its own words as "Interview Experience – Role – Company" with each round and its questions, and adds it to `blog/queue`. Pushing it starts the blog publisher, so it goes live within minutes (the 9:15 AM schedule is a backup).

## Job alert mails (package `jobsearch`)

- **When:** every day at 7 AM India time (before the 9 AM cold email). It reads the job alert mails that came to Gmail in the last 26 hours, using the same Gmail login as the reply checker. It looks in All Mail (inbox, tabs, labels, archive), Spam and Bin. Read only: nothing is marked read, moved or deleted in Gmail.
- **Platforms:** Hirist, Indeed, Glassdoor, LinkedIn and Naukri. Each job's link gives its id (`hirist-1685819`, `indeed-6c3fa2522756e1ff`, ...), so there is no limit on alerts and the same job is never saved twice. Other mails from these senders (group posts, tips) have no job links and are skipped.
- **What is saved** (same `jobs` collection, `platform` = `EMAIL_ALERT`, `source` = Hirist / Indeed / ...): title, company, location, country (IN for Indian sites), remote, apply link (clean, without tracking), salary, posted date ("2 days ago" from the mail), and a short description (experience, salary, the mail's short text). Then fit, javaJob, emails, experience and dedupeKey are worked out the same way as for the job search.
- **Company careers alerts:** mails from companies listed in `job-alerts.company-senders` (now Honeywell) are read too. They only list job titles, so each link whose text looks like a job title is saved with the title, company, link, country IN and the mail's date (no city, experience or email, so the cold email will not use them). Add a company with one more `sender` / `company` pair in application.yaml.
- **Hirist pages:** for Hirist jobs the job page is opened for the full description and "Posted on" date (at most 40 pages a run, 1 second apart). LinkedIn, Indeed and Glassdoor pages block servers, so those jobs keep the mail data only, and usually have no email.
- **Same rules as the job search:** India only, a saved job is never changed (your status stays), and the same company + title + city from another site within 30 days is skipped. The same site with a different job id (e.g. 5 Accenture openings on LinkedIn) is saved, and a LinkedIn alert job the job search already saved is not saved again.
- **Run now:** `POST /api/jobs/alerts/run` with `X-Admin-Key`. It answers how many mails and jobs were read, saved and skipped, per platform.
- **Turn off without a deploy:** add `Environment="JOB_ALERTS_ENABLED=false"` in a systemd drop-in.

## Daily cold email (package `coldemail`)

- **When:** every day at 9 AM India time. It takes the Java jobs saved in the last 24 hours that have an email and no cold email yet.
- **Which email:** Template 1 (`cold-match.html`) for MATCH jobs. Template 2 (`cold-ask.html`, asks about junior roles) for CHECK and TOO_SENIOR. "Hi Name," when the address looks like a person's name, otherwise "Hi,".
- **Who is skipped:** accommodation, disability or privacy inboxes; contacts that are FAILED or RESPONDED; anyone emailed in the last 7 days; the same person twice in one run.
- **What is saved:** each send goes into `email_contacts` (same as the outreach module). The job gets `coldEmailedAt` and `coldEmailedTo`.
- **Link tracking:** Chronicle, Coupon, Resume, LinkedIn and GitHub links point to `https://chronicle09.vercel.app/r/<token>`. The frontend tells this backend (`POST /api/links/{token}/click`, public) and redirects. Links are in `email_outreach.email_links`, clicks in `email_link_clicks`. A click within 2 minutes of sending, or from a scanner, is marked `suspectedBot`. The contacts page shows "opened Resume, Coupon" for real clicks.
- **Try it first:** `POST /api/cold-email/run?dryRun=true` with `X-Admin-Key` (the outreach admin key) lists who would get which email, without sending. `dryRun=false` sends now.

Server settings (systemd drop-in, never in Git):

```bash
ssh anmol@56.228.35.2
printf '[Service]\nEnvironment="COLD_EMAIL_PHONE=+91 XXXXXXXXXX"\n' | sudo tee /etc/systemd/system/chronicle-backend.service.d/coldemail.conf
sudo chmod 600 /etc/systemd/system/chronicle-backend.service.d/coldemail.conf
sudo systemctl daemon-reload && sudo systemctl restart chronicle-backend
```

To stop the daily emails without a deploy, add `Environment="COLD_EMAIL_ENABLED=false"`.

## Server logs (last 7 days)

`src/main/resources/logback-spring.xml` writes logs to the console (so `journalctl` still works) and to files:

```
/var/log/chronicle-backend/
  all.log        everything
  info.log       only INFO lines
  error.log      only ERROR lines
  archived/      one zipped file per kind per day, e.g. all-2026-12-22.log.gz
```

- At midnight, each file moves to `archived/`. Archives older than **7 days** are deleted, and each kind is capped at 300 MB in total.
- The folder comes from the `LOG_DIR` environment variable. Without it (laptop, GitHub tests) logs go to `./logs` (ignored by git).

**One-time server setup:**

```bash
SVC_USER=$(systemctl show -p User --value chronicle-backend); SVC_USER=${SVC_USER:-root}
sudo mkdir -p /var/log/chronicle-backend/archived
sudo chown -R "$SVC_USER":"$SVC_USER" /var/log/chronicle-backend
printf '[Service]\nEnvironment="LOG_DIR=/var/log/chronicle-backend"\n' | sudo tee /etc/systemd/system/chronicle-backend.service.d/logs.conf
sudo systemctl daemon-reload && sudo systemctl restart chronicle-backend
```

**Reading logs:** `tail -f /var/log/chronicle-backend/all.log`, `less /var/log/chronicle-backend/error.log`, `zcat /var/log/chronicle-backend/archived/error-2026-12-22.log.gz`.

## Email designs

Every email (confirm email, reset password, login code, sharing and edit requests, Buy Together login code)
uses the HTML designs in `src/main/resources/email-templates/`. Words like `{{name}}` and `{{link}}` are filled in
by `EmailTemplates`, which HTML-escapes every value. Each email also has a plain-text version.
To change a design, edit its `.html` file there.

## Stories list, likes, comments and delete

- `GET /blogs` returns the **most-liked stories first** (equal likes: newest first). Each story has a `likeCount`.
- `GET /likes/blogs/{id}/count` returns `{ likes, likedByMe, people }`. `people` holds the names of the latest 50 people who liked it, newest first.
- Comments come with `authorName` (the commenter's account name, or "Reader" if they have none).
- `DELETE /blogs/{id}` deletes a story with its likes, comments and sharing. Only the author can (204). Not logged in: 401. Someone else: 403.

## Sharing, private posts and edit requests (like Google Docs)

**Who can read:** `visibility` is `PUBLIC` (default, everyone) or `PRIVATE` (only the author and people added).
A private post answers 404 to everyone else and is left out of `GET /blogs` and the sitemap.

**Who can edit:** `editPolicy` is
- `ONLY_ME`: just the author, even if editors were added.
- `EDITORS`: the author and the editors they added.
- `ANYONE_CAN_REQUEST` (default): same as `EDITORS`, and readers can click "Request to edit".

**Adding people:** people added by email get access **straight away**, with no accept step, plus an email.
Access follows the email, so someone without an account can register later with that email.

Publish with everything in one call:

```bash
curl -X POST https://chronicle-blogs.duckdns.org/blogs \
  -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -d '{"title":"Learn OS - Part 3","content":"...","visibility":"PRIVATE","editPolicy":"EDITORS",
       "editors":["a@gmail.com","b@gmail.com"],"viewers":["c@gmail.com"],"appUrl":"https://chronicle09.vercel.app"}'
```

If any email in the lists is wrong, nothing is saved and you get 400 with the bad email. Each list can have at most 20 emails.

| Method | Path | Who | What |
|---|---|---|---|
| GET | `/blogs/{id}/access` | anyone | `{ owner, canEdit, canRequest, requested, visibility, editPolicy }` |
| PATCH | `/blogs/{id}/settings` | author | `{ visibility, editPolicy }` |
| GET | `/blogs/{id}/permissions` | author | everyone added or asking: role `EDITOR`/`VIEWER`, status `ACCEPTED`, `REQUESTED`, `DECLINED`, `REVOKED` |
| POST | `/blogs/{id}/permissions` | author | `{ email, role, appUrl }`: add now (adding again changes the role) |
| DELETE | `/blogs/{id}/permissions/{pid}` | author | remove access right away |
| POST | `/blogs/{id}/edit-requests` | logged-in reader | ask to edit; the author gets an email with Approve / Decline |
| POST | `/blogs/{id}/permissions/{pid}/approve` or `/decline` | author | answer a request from the Share dialog |
| GET | `/requests/{token}` | author | the page from the request email (needs the author's login, not just the link) |
| POST | `/requests/{token}/approve` or `/decline` | author | answer from the email page; the reader gets an email with the answer |
| GET | `/blogs/shared-with-me` | logged in | stories you were added to, with your role |
| GET/POST | `/invites/{token}`, `/accept`, `/decline` | | old-style invites sent before direct access; still work for 7 days |

- Limits: an author can add 50 people a day; a reader can send 10 edit requests a day.
- Editing (`PUT /blogs/{id}` and the live edit) checks the same rules on every save.

## Health and monitoring

- `GET /health/live` answers `{"status":"UP"}` as soon as the app runs. The deploy check uses it.
- `GET /health` also pings MongoDB and answers 503 with `"status":"DOWN"` if the database can't be reached.
- The **Health check** workflow opens `https://chronicle-blogs.duckdns.org/health` at 9 AM, 3 PM and 9 PM India time, trying 3 times. If the site isn't up, the run fails and GitHub emails you.

## Blog publishing

Posts for the blog live in `blog/` as plain text files (see `blog/README.md`):

- **Publish blog posts** runs every morning at 9:15 AM India time. It logs in as the account in `BLOG_EMAIL` / `BLOG_PASSWORD`, posts the oldest file in `blog/queue` to `POST /blogs`, and moves it to `blog/published`. Run it by hand with a count to publish several at once.
- A broken file is reported and skipped, so it never blocks the queue.
- Changes under `blog/` don't trigger CI or a deploy.


```bash
mvn spring-boot:run
```

The backend listens on `http://localhost:8080` by default. Set `SERVER_PORT`, `SPRING_DATA_MONGODB_URI` and the other values through environment variables when deploying.

| Variable | Used by | Purpose |
|---|---|---|
| `SPRING_DATA_MONGODB_URI` | all | MongoDB connection string |
| `JWT_SECRET` | users, blog, coupons | Signing secret for their tokens |
| `BT_JWT_SECRET` | Buy Together | Signing secret for Buy Together tokens, at least 32 characters |
| `BT_CORS_ALLOWED_ORIGINS` | Buy Together | Allowed frontend origins (default: localhost and `https://*.vercel.app`) |
| `BT_OTP_SENDER` | Buy Together | `log` prints OTPs to the server log; `twilio` sends a real SMS |
| `BT_TWILIO_ACCOUNT_SID` | Buy Together | Twilio account SID, needed with `twilio` |
| `BT_TWILIO_AUTH_TOKEN` | Buy Together | Twilio auth token, needed with `twilio` |
| `BT_TWILIO_FROM_NUMBER` | Buy Together | Twilio phone number, e.g. `+15551234567` |
| `BT_EMAIL_OTP_SENDER` | Buy Together | `log` prints email OTPs to the server log; `smtp` sends real emails |
| `BT_MAIL_USERNAME` / `BT_MAIL_PASSWORD` | Buy Together | SMTP login (for Gmail, the address and an app password) |
| `BT_MAIL_HOST` / `BT_MAIL_PORT` | Buy Together | SMTP server, default `smtp.gmail.com` / `587` (AWS blocks port 25) |
| `BT_GOOGLE_CLIENT_ID` | Buy Together | OAuth client id for Google login; Google login is off while empty |
| `USER_JWT_PRIVATE_KEY` | User Service | RSA private key (base64 PKCS#8) that signs access tokens. Required |
| `USER_JWT_GENERATE_IF_MISSING` | User Service | `true` only for local runs without a key (default `false`) |
| `JWT_SECRET` | User Service | Secret for the old HS256 token, used until the frontends move to the new login. Set your own on the server |
| `USER_LINK_ORIGINS` | User Service | Frontends email links may open, default Blog, Coupon and `http://localhost:3000` |
| `USER_MAIL_SENDER` | User Service | `log` or `smtp`; defaults to `BT_EMAIL_OTP_SENDER`. Uses the `spring.mail` (`BT_MAIL_*`) account |
| `USER_SMS_SENDER` | User Service | `log` or `twilio`; defaults to `BT_OTP_SENDER`. Uses the `BT_TWILIO_*` account |
| `USER_SMS_DAILY_LIMIT` | User Service | Most SMS codes per day, default 100 |
| `USER_GOOGLE_CLIENT_ID` | User Service | Google OAuth client id; defaults to `BT_GOOGLE_CLIENT_ID`. Google login is off while empty |
| `CORS_ALLOWED_ORIGIN_PATTERNS` | All | Frontends allowed to call the APIs, default `http://localhost:*,http://127.0.0.1:*,https://*.vercel.app` |
| `EMAIL_OUTREACH_GMAIL_USERNAME` / `EMAIL_OUTREACH_GMAIL_APP_PASSWORD` | Email outreach | Gmail used for IMAP. If unset, falls back to `BT_MAIL_USERNAME` / `BT_MAIL_PASSWORD` (the same account) |
| `EMAIL_OUTREACH_BUCKET` | Email outreach | Private S3 bucket for template PDFs; templates are off while empty |
| `EMAIL_OUTREACH_BUCKET_REGION` | Email outreach | Bucket region, default `eu-north-1` |
| `EMAIL_OUTREACH_ADMIN_KEY` | Email outreach | Secret for the `X-Admin-Key` header; template endpoints are off while empty |
| `EMAIL_OUTREACH_DB` | Email outreach | Database holding `email_contacts` and `sync_state`, default `email_outreach` |

## Build and tests

```bash
mvn verify
```

The tests start the whole application and check that the modules don't get in each other's way: existing endpoints stay open, and Buy Together endpoints sit under their prefix and require login. They also run Buy Together's unit tests. GitHub Actions runs them on every push.
