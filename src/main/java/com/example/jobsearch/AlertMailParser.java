package com.example.jobsearch;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads jobs out of a job alert mail. Every job in these mails is a link to the job page followed by a few short
 * lines (title, company, location, salary, age...). The link gives the job id; the lines are sorted into fields by
 * what they look like, and the rest is read in the platform's order.
 */
final class AlertMailParser {

    private static final int MAX_LINES_PER_JOB = 10;
    private static final int MAX_FIELD = 150;

    private static final Pattern PARTS = Pattern.compile("\\s+[·•|]\\s+");
    private static final Pattern RATING = Pattern.compile("^\\d(?:[.,]\\d)?\\s*★?$|^★+$");
    private static final Pattern SALARY = Pattern.compile("₹|\\bINR\\b|\\bLPA\\b|\\blakhs?\\b|\\bLacs?\\b|\\b(?:Employer|Glassdoor) Est\\.|"
            + "\\d[\\d,.]*\\s*(?:[KkLl])?\\s*(?:a|per|/)\\s*(?:month|year|annum|hour)\\b|Not disclosed", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPERIENCE = Pattern.compile("^(?:\\d{1,2}\\s*(?:-|–|to)\\s*\\d{1,2}|\\d{1,2}\\+?)\\s*(?:yrs?|years?)(?:\\s+(?:of\\s+)?exp(?:erience)?)?$|^fresher$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AGE = Pattern.compile("^(?:posted\\s+)?(?:just posted|today|new|(\\d{1,2})\\+?\\s*(h|hr|hrs|hours?|d|days?|w|weeks?|mo|months?)(?:\\s+ago)?)$",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> NOISE = Set.of("easily apply", "easy apply", "actively recruiting", "promoted", "apply now", "apply",
            "view job", "view details", "urgently hiring", "be an early applicant", "responsive employer", "hiring multiple candidates",
            "new", "remote", "save", "save job", "top applicant", "early applicant", "verified", "alumni", "school alumni",
            "see all jobs", "view all jobs", "see all matching jobs", "see all matching jobs →", "show more jobs");
    private static final Pattern REMOTE = Pattern.compile("\\b(?:remote|work from home|wfh|anywhere)\\b", Pattern.CASE_INSENSITIVE);

    private AlertMailParser() {
    }

    /**
     * @param html       the HTML part (may be null)
     * @param plain      the text part (may be null; used for the short text under Indeed jobs, and when there is no HTML)
     * @param receivedAt when the mail came, to turn "2 days ago" into a date
     */
    static List<AlertJob> parse(AlertPlatform platform, String html, String plain, Instant receivedAt) {
        List<String> lines = html != null ? AlertMailText.htmlLines(html) : linesFromPlain(plain);
        Map<String, Block> blocks = blocks(platform, lines);
        Map<String, String> snippets = platform == AlertPlatform.INDEED ? indeedSnippets(plain) : Map.of();
        List<AlertJob> jobs = new ArrayList<>();
        for (Block b : blocks.values()) {
            AlertJob job = job(platform, b, receivedAt, snippets.get(b.id));
            if (job != null) jobs.add(job);
        }
        return jobs;
    }

    /** In a text-only mail the links are bare lines; mark them the same way the HTML reader does. */
    private static List<String> linesFromPlain(String plain) {
        List<String> lines = new ArrayList<>();
        for (String l : AlertMailText.plainLines(plain)) {
            lines.add(l.startsWith("http") && !l.contains(" ") ? AlertMailText.LINK + l : l);
        }
        return lines;
    }

    private static final class Block {
        final String id;
        final String link;
        final List<String> lines = new ArrayList<>();

        Block(String id, String link) {
            this.id = id;
            this.link = link;
        }
    }

    /** Job link, then its text lines until the next link of any kind. The same job linked twice in a row is one block. */
    private static Map<String, Block> blocks(AlertPlatform platform, List<String> lines) {
        Map<String, Block> blocks = new LinkedHashMap<>();
        Block current = null;
        for (String line : lines) {
            if (line.startsWith(AlertMailText.LINK)) {
                Matcher m = platform.jobLink().matcher(AlertMailText.decodeLink(line.substring(AlertMailText.LINK.length())));
                if (m.find()) {
                    String id = platform.jobId(m);
                    Block existing = blocks.get(id);
                    if (existing == null) {
                        existing = new Block(id, platform.link(m));
                        blocks.put(id, existing);
                    }
                    current = existing;
                } else if (current != null && !current.lines.isEmpty()) {
                    current = null; // another link (footer, "see all", app store): the job's lines have ended
                }
                continue;
            }
            if (current != null && current.lines.size() < MAX_LINES_PER_JOB) current.lines.add(line);
        }
        return blocks;
    }

    private static AlertJob job(AlertPlatform platform, Block b, Instant receivedAt, String snippet) {
        String experience = null;
        String salary = null;
        Instant postedAt = null;
        boolean remote = false;
        List<String> text = new ArrayList<>();
        for (String line : b.lines) {
            for (String part : PARTS.split(line)) {
                String p = part.trim();
                String lower = p.toLowerCase(Locale.ROOT);
                if (p.isEmpty() || RATING.matcher(p).matches()) continue;
                if (NOISE.contains(lower)) {
                    if (lower.equals("remote")) remote = true;
                    continue;
                }
                if (experience == null && EXPERIENCE.matcher(p).matches()) {
                    experience = p;
                    continue;
                }
                Matcher age = AGE.matcher(p);
                if (age.matches()) {
                    if (postedAt == null) postedAt = ago(age, receivedAt);
                    continue;
                }
                if (salary == null && SALARY.matcher(p).find() && p.length() <= 80) {
                    salary = p;
                    continue;
                }
                if (p.length() > MAX_FIELD) {
                    if (snippet == null) snippet = p;
                    continue;
                }
                text.add(p);
            }
        }
        String title = null;
        String company = null;
        String location = null;
        for (int i = 0; i < text.size() && i < platform.order().size(); i++) {
            switch (platform.order().get(i)) {
                case TITLE -> title = text.get(i);
                case COMPANY -> company = text.get(i);
                case LOCATION -> location = text.get(i);
            }
        }
        if (title == null) return null; // a link with no job text (logo, button)
        if (location == null && remote) location = "Remote";
        return new AlertJob(b.id, platform, b.link, title, company, location, experience, salary, snippet, postedAt);
    }

    /** "2 days ago", "13d", "5 hours ago", "Just posted" → a time before the mail came. */
    static Instant ago(Matcher age, Instant receivedAt) {
        if (age.group(1) == null) return receivedAt;
        long n = Long.parseLong(age.group(1));
        String unit = age.group(2).toLowerCase(Locale.ROOT);
        Duration d;
        if (unit.startsWith("h")) d = Duration.ofHours(n);
        else if (unit.startsWith("w")) d = Duration.ofDays(7 * n);
        else if (unit.startsWith("mo")) d = Duration.ofDays(30 * n);
        else d = Duration.ofDays(n);
        return receivedAt.minus(d);
    }

    /**
     * Indeed's text part has, per job: title, "company - city", [salary], [Easily apply], short text, age, link.
     * The short text is the line two above the link. @return job id → short text
     */
    static Map<String, String> indeedSnippets(String plain) {
        Map<String, String> snippets = new HashMap<>();
        List<String> lines = AlertMailText.plainLines(plain);
        for (int i = 2; i < lines.size(); i++) {
            Matcher m = AlertPlatform.INDEED.jobLink().matcher(lines.get(i));
            if (!m.find()) continue;
            String candidate = lines.get(i - 2);
            if (AGE.matcher(lines.get(i - 1)).matches() && candidate.length() > 40 && !SALARY.matcher(candidate).find()) {
                snippets.put(AlertPlatform.INDEED.jobId(m), candidate);
            }
        }
        return snippets;
    }

    static boolean looksRemote(String location) {
        return location != null && REMOTE.matcher(location).find();
    }
}
