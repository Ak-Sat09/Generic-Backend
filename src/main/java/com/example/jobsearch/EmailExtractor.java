package com.example.jobsearch;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Email IDs written in a job's text, lower case, without duplicates, in the order found. */
final class EmailExtractor {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}");
    /** Things that look like emails but are file names, e.g. logo@2x.png. */
    private static final Set<String> FILE_ENDINGS = Set.of("png", "jpg", "jpeg", "gif", "svg", "webp", "bmp", "ico");
    private static final Set<String> FAKE_DOMAINS = Set.of("example.com", "domain.com", "email.com", "yourcompany.com", "company.com");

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
                found.add(email);
            }
        }
        return new ArrayList<>(found);
    }
}
