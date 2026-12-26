"""Publish the oldest posts in blog/queue to the blog, then move them to blog/published.

A post file is plain text:

    Title: The title of the post
    Category: INTERVIEW_EXPERIENCE      (optional: INTERVIEW_EXPERIENCE, BACKEND, CAREER, CLOUD, GENERAL)

    First paragraph.

    Second paragraph.

Each line becomes a paragraph on the site, so no markdown symbols. Files publish in name order.
"""
import argparse
import json
import os
import pathlib
import sys
import urllib.error
import urllib.request

CATEGORIES = {"INTERVIEW_EXPERIENCE", "BACKEND", "CAREER", "CLOUD", "GENERAL"}
API = os.environ.get("BLOG_API", "https://chronicle-blogs.duckdns.org")
QUEUE = pathlib.Path("blog/queue")
PUBLISHED = pathlib.Path("blog/published")


def call(path, body, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(API + path, data=json.dumps(body).encode(), headers=headers, method="POST")
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.loads(error.read() or b"{}")
        except ValueError:
            return error.code, {}


def login(email, password):
    status, body = call("/api/users/auth/login", {"email": email, "password": password})
    if status == 200 and body.get("success"):
        return body["data"]["accessToken"]
    # older server without the new login
    status, body = call("/api/users/login", {"email": email, "password": password})
    if status == 200 and body.get("success"):
        return body["data"]
    sys.exit(f"Login failed (HTTP {status}): {body.get('message', 'no message')}")


def read_post(path):
    lines = path.read_text(encoding="utf-8").strip().splitlines()
    if not lines or not lines[0].startswith("Title:"):
        raise ValueError("first line must be 'Title: ...'")
    title = lines[0][len("Title:"):].strip()
    rest = lines[1:]
    category = "GENERAL"
    if rest and rest[0].startswith("Category:"):
        category = rest[0][len("Category:"):].strip().upper()
        rest = rest[1:]
        if category not in CATEGORIES:
            raise ValueError(f"unknown category '{category}'")
    content = "\n".join(rest).strip()
    if not title or len(title) > 200:
        raise ValueError("title must be 1 to 200 characters")
    if not content:
        raise ValueError("the post has no content")
    return title, category, content


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--count", type=int, default=1)
    count = max(1, parser.parse_args().count)

    posts = sorted(QUEUE.glob("*.txt"))
    if not posts:
        print("Queue is empty: nothing to publish")
        return 0

    token = login(os.environ["BLOG_EMAIL"], os.environ["BLOG_PASSWORD"])
    PUBLISHED.mkdir(parents=True, exist_ok=True)
    failures = 0
    published = 0
    for path in posts:
        if published == count:
            break
        try:
            title, category, content = read_post(path)
        except ValueError as problem:
            print(f"Skipped {path.name}: {problem}")
            failures += 1
            continue
        status, body = call("/blogs", {"title": title, "content": content, "category": category}, token)
        if status == 200:
            path.rename(PUBLISHED / path.name)
            published += 1
            print(f"Published '{title}' (id {body.get('id', '?')})")
        else:
            print(f"Failed '{title}': HTTP {status} {body.get('message', '')}")
            failures += 1
    # a broken file never uses up the day's slot: it is reported and the next good post goes out instead
    print(f"{published} published, {failures} failed, {len(list(QUEUE.glob('*.txt')))} left in the queue")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
