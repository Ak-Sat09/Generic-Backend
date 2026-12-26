package com.example.jobsearch;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A company's own careers alert (Honeywell and the like, often sent by Oracle, Workday or SuccessFactors). These
 * mails are just a list of job titles, each a link. There is no city, experience or job id, so a job is a link whose
 * text looks like a job title. The id is made from the company, the title and the day, so the same mail read twice
 * saves nothing new; the same role again within 30 days is skipped by the usual company + title + city rule.
 */
final class CompanyAlertParser {

    private static final Pattern ROLE = Pattern.compile("\\b(?:engineer|engr|developer|programmer|architect|analyst|scientist|"
            + "intern|internship|trainee|graduate|fresher|scrum master|tester|qa|sde|devops|sre|designer|administrator|consultant|"
            + "specialist|lead|manager|associate|technician|software|java|backend|frontend|full ?stack)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_A_JOB = Pattern.compile("\\b(?:unsubscribe|see all|view all|all opportunities|all jobs|privacy|"
            + "profile|preferences|sign in|log in|manage|update your|terms)\\b", Pattern.CASE_INSENSITIVE);
    private static final int MAX_TITLE = 120;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private CompanyAlertParser() {
    }

    static List<AlertJob> parse(JobAlertProperties.CompanySender company, String html, Instant receivedAt) {
        List<AlertJob> jobs = new ArrayList<>();
        List<String> lines = AlertMailText.htmlLines(html);
        String day = receivedAt.atZone(INDIA).toLocalDate().toString();
        for (int i = 0; i < lines.size() - 1; i++) {
            String line = lines.get(i);
            if (!line.startsWith(AlertMailText.LINK)) continue;
            String link = line.substring(AlertMailText.LINK.length());
            String title = lines.get(i + 1);
            if (title.startsWith(AlertMailText.LINK) || !link.startsWith("http")) continue;
            if (title.length() > MAX_TITLE || !ROLE.matcher(title).find() || NOT_A_JOB.matcher(title).find()) continue;
            String id = "company-" + hash(company.sender() + "|" + title.toLowerCase(Locale.ROOT) + "|" + day + "|" + jobs.size());
            jobs.add(new AlertJob(id, AlertPlatform.COMPANY, link, title, company.company(), null, null, null, null, receivedAt));
        }
        return jobs;
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
