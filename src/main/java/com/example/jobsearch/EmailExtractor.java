package com.example.jobsearch;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Email IDs written in a job's text, lower case, without duplicates, in the order found. Skips file names,
 * placeholder domains and addresses that are not hiring contacts (privacy, noreply, support...).
 */
final class EmailExtractor {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}");
    /** Things that look like emails but are file names, e.g. logo@2x.png. */
    private static final Set<String> FILE_ENDINGS = Set.of("png", "jpg", "jpeg", "gif", "svg", "webp", "bmp", "ico");
    private static final Set<String> FAKE_DOMAINS = Set.of("example.com", "domain.com", "email.com", "yourcompany.com", "company.com");
    /** Addresses that are not a hiring contact. */
    private static final List<String> NOT_HIRING = List.of("accommodation", "privacy", "noreply", "no-reply", "support", "abuse");

    private EmailExtractor() {
    }

    static List<String> find(String... texts) {
        Set<String> found = new LinkedHashSet<>();
        for (String text : texts) {
            if (text == null) continue;
            Matcher m = EMAIL.matcher(text);
            while (m.find()) {
                String email = m.group().toLowerCase(Locale.ROOT);
                String domain = email.substring(email.indexOf('@') + 1);
                String ending = domain.substring(domain.lastIndexOf('.') + 1);
                if (FILE_ENDINGS.contains(ending) || FAKE_DOMAINS.contains(domain) || email.startsWith(".")) continue;
                if (NOT_HIRING.stream().anyMatch(email::contains)) continue;
                found.add(email);
            }
        }
        return new ArrayList<>(found);
    }
}
