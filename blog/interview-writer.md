# Daily interview experience writer

A Claude scheduled task follows this file every morning (8:13 AM India time) and adds one post to `queue/`.
Pushing it starts the **Publish blog posts** workflow, which puts it on the blog within a few minutes. Change this file to change what gets written.

## Focus

1. Java backend roles for 0 to 1 year: SDE 1, Associate / Junior Software Engineer, Java Developer, Backend Developer, internships.
2. Then any other software role (full stack, frontend, data, QA) if nothing Java is found.
3. India first, but other countries are fine.

## Where to look (public feeds only, no login)

- https://medium.com/feed/tag/interview-experience
- https://medium.com/feed/tag/java-interview
- https://medium.com/feed/tag/software-engineer-interview
- https://www.reddit.com/r/developersIndia/search.rss?q=interview+experience&restrict_sr=1&sort=new
- https://www.reddit.com/r/cscareerquestions/search.rss?q=interview+experience&restrict_sr=1&sort=new
- https://www.reddit.com/r/javahelp/search.rss?q=interview&restrict_sr=1&sort=new
- If a feed can't be read, a web search for "interview experience java developer fresher" (last week) is fine.

Never read sites that need a login, and never sites that forbid it (LeetCode, GeeksforGeeks).

## Rules

- Pick one post that names the company and the role and describes the rounds. Skip posts without real rounds or questions.
- Skip any source link already listed in `sources.txt`.
- Write everything in your own words. Keep only the facts: company, role, rounds, questions, result. No copied paragraphs; at most one short quote (under 15 words) per post.
- No candidate names, usernames or anything personal. Never invent questions that the source does not mention.
- If no usable post is found, write a normal post from `topics.md` instead, with the matching category (BACKEND, CAREER or CLOUD).
- If `queue/` already has 3 or more posts, write nothing that day.

## Template

Plain text. Each line shows as a paragraph on the site, so no markdown symbols (#, **, -, bullet lists).

```
Title: Interview Experience – <Role> – <Company>
Category: INTERVIEW_EXPERIENCE

Role: <role> (<experience asked, e.g. 0–1 years>)
Company: <company>
Location: <city or Remote, or Not shared>
Total rounds: <n>
Result: <Selected / Rejected / Not shared>

Round 1 – <type, e.g. Online Assessment>
<one or two lines about the round: length, platform, difficulty>
Q1: <question>
Q2: <question>

Round 2 – <type, e.g. Technical (DSA and Java)>
Q1: ...

(one block per round)

How to prepare: <two or three lines of practical tips for this kind of interview>

Source: <link to the original post>

Written with AI assistance.
```

## File and record

- File name: `queue/<YYYY-MM-DD>-ie-<company>-<role>.txt` (lowercase, words joined with `-`).
- Add the source link as a new line in `sources.txt`.
- Commit only files in `blog/`, author `Anmol Mehla <166195625+Ak-Sat09@users.noreply.github.com>`, message `Add interview experience: <Company> <Role>`, no co-author lines, and push to `main`.
