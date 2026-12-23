package com.example.jobsearch;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the experience a job asks for from its text. Only numbers followed by "year"/"yr" count, so
 * salary ranges are never taken as experience.
 * "0-1 year" gives 0..1, "3+ years" gives 3..null, "fresher" gives 0..0, nothing gives null..null.
 */
final class ExperienceParser {

    private static final String YEARS = "\\s*(?:years?|yrs?)\\b";
    private static final String NUM = "(?<![\\d.])(\\d{1,2})(?![\\d.])";
    private static final Pattern RANGE = Pattern.compile(NUM + "\\s*(?:-|–|—|to)\\s*" + NUM + "\\s*\\+?" + YEARS);
    private static final Pattern PLUS = Pattern.compile(NUM + "\\s*\\+" + YEARS);
    private static final Pattern MINIMUM = Pattern.compile("(?:minimum|min\\.?|at least|atleast)\\s*(?:of\\s*)?" + NUM + YEARS);
    private static final Pattern PLAIN = Pattern.compile(NUM + YEARS + "\\s*(?:of\\s+)?(?:relevant\\s+|hands-on\\s+|professional\\s+|work\\s+)?(?:experience|exp)\\b");
    private static final Pattern FRESHER = Pattern.compile("\\b(?:freshers?|no experience required|0 experience)\\b");

    private ExperienceParser() {
    }

    record Experience(Integer min, Integer max) {
        static final Experience UNKNOWN = new Experience(null, null);
    }

    static Experience parse(String title, String description) {
        String text = ((title == null ? "" : title) + "\n" + (description == null ? "" : description)).toLowerCase(Locale.ROOT);
        if (text.isBlank()) return Experience.UNKNOWN;

        Matcher m = RANGE.matcher(text);
        while (m.find()) {
            int min = Integer.parseInt(m.group(1));
            int max = Integer.parseInt(m.group(2));
            if (min <= max && max <= 40) return new Experience(min, max);
        }
        m = PLUS.matcher(text);
        if (m.find()) return new Experience(Integer.parseInt(m.group(1)), null);
        m = MINIMUM.matcher(text);
        if (m.find()) return new Experience(Integer.parseInt(m.group(1)), null);
        m = PLAIN.matcher(text);
        if (m.find()) {
            int years = Integer.parseInt(m.group(1));
            if (years <= 40) return years == 0 ? new Experience(0, 0) : new Experience(years, null);
        }
        if (FRESHER.matcher(text).find()) return new Experience(0, 0);
        return Experience.UNKNOWN;
    }
}
