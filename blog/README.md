# Blog posts

Posts for the Chronicle blog, published automatically.

- `queue/` holds posts waiting to go live. Every morning at 9:15 AM India time, the **Publish blog posts** workflow publishes the oldest one and moves it to `published/`.
- To publish several at once: **Actions → Publish blog posts → Run workflow**, and set the count.
- `topics.md` is the list the weekly writer picks new topics from.

## Post format

Plain text, one file per post, named so they sort in order (`2026-12-12-01-short-name.txt`):

```
Title: The title of the post

First paragraph.

Second paragraph.

Written with AI assistance.
```

The site shows each line as a paragraph, so use no markdown symbols (`#`, `**`, lists). Keep the title under 200 characters.

## One-time setup

- A blog account to post as (for example "Chronicle Editorial").
- Repository secrets `BLOG_EMAIL` and `BLOG_PASSWORD` for that account.

Without them the workflow is skipped with a warning.
