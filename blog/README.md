# Blog posts

Posts for the Chronicle blog, published automatically.

- `queue/` holds posts waiting to go live. The **Publish blog posts** workflow publishes the oldest one and moves it to `published/` as soon as a new post is pushed to `queue/`, and again every morning at 9:15 AM India time as a backup.
- To publish several at once: **Actions → Publish blog posts → Run workflow**, and set the count.
- `interview-writer.md` is the rule book for the daily interview experience writer (a Claude scheduled task at 8:13 AM India time that adds one post to `queue/`). `sources.txt` lists the source links already used.
- `topics.md` is the fallback list of topics when no interview experience is found.

## Post format

Plain text, one file per post, named so they sort in order (`2026-12-12-01-short-name.txt`):

```
Title: The title of the post
Category: INTERVIEW_EXPERIENCE

First paragraph.

Second paragraph.

Written with AI assistance.
```

The `Category:` line is optional (INTERVIEW_EXPERIENCE, BACKEND, CAREER, CLOUD or GENERAL; GENERAL when left out). The site shows each line as a paragraph, so use no markdown symbols (`#`, `**`, lists). Keep the title under 200 characters.

## One-time setup

- A blog account to post as (for example "Chronicle Editorial").
- Repository secrets `BLOG_EMAIL` and `BLOG_PASSWORD` for that account.

Without them the workflow is skipped with a warning.
