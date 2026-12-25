package com.example.jobsearch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the job description and "Posted on" date from a Hirist job page. Only hirist.tech / hirist.com links. */
@Component
class HiristPageReader implements JobPageReader {

    private static final Logger log = LoggerFactory.getLogger(HiristPageReader.class);
    private static final Pattern HIRIST = Pattern.compile("^https://www\\.hirist\\.(?:tech|com)/j/[a-z0-9-]+$");
    private static final Pattern POSTED = Pattern.compile("Posted on\\s*:?\\s*(\\d{2}/\\d{2}/\\d{4})");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final List<String> END = List.of("Similar jobs", "Report this job", "Apply on hirist", "Download the hirist app");
    private static final int MAX_DESCRIPTION = 8000;

    private final HttpClient http;
    private final JobAlertProperties properties;

    HiristPageReader(JobAlertProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(properties.pageTimeout()).build();
    }

    @Override
    public Optional<Details> read(String url) {
        if (url == null || !HIRIST.matcher(url).matches()) return Optional.empty();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(properties.pageTimeout())
                    .header("User-Agent", "Mozilla/5.0 (compatible; ChronicleJobAlerts/1.0)")
                    .header("Accept", "text/html").GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.info("Hirist page {} answered {}", url, response.statusCode());
                return Optional.empty();
            }
            return details(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.info("Could not read Hirist page {}: {}", url, e.toString());
            return Optional.empty();
        }
    }

    /** The text between "Job Description" and the first "Similar jobs"-like line. */
    static Optional<Details> details(String html) {
        List<String> lines = AlertMailText.htmlLines(html).stream().filter(l -> !l.startsWith(AlertMailText.LINK)).toList();
        String all = String.join("\n", lines);
        java.time.Instant posted = null;
        Matcher p = POSTED.matcher(all);
        if (p.find()) {
            try {
                posted = LocalDate.parse(p.group(1), DATE).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant();
            } catch (DateTimeParseException ignored) {
                // keep the mail's date
            }
        }
        int start = all.indexOf("Job Description");
        if (start < 0) return posted == null ? Optional.empty() : Optional.of(new Details(null, posted));
        int end = all.length();
        for (String marker : END) {
            int at = all.indexOf(marker, start);
            if (at > start && at < end) end = at;
        }
        String description = all.substring(start + "Job Description".length(), end).trim();
        if (description.length() > MAX_DESCRIPTION) description = description.substring(0, MAX_DESCRIPTION);
        return Optional.of(new Details(description.isEmpty() ? null : description, posted));
    }
}
