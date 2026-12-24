package com.example.jobsearch;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the experience a job asks for from its text. Only numbers followed by "year"/"yr" count, so
 * salary ranges are never taken as experience, and a company's age ("57 years of profitability",
 * "since 1998, 25+ years of excellence") is ignored.
 * "0-1 year" gives 0..1, "3+ years" / "more than 3 years" / "minimum 3 years" / "at least 3 years" give
 * 3..null, "fresher" gives 0..0, nothing gives null..null.
 */
final class ExperienceParser {

    private static final String YEARS = "\\s*(?:years?|yrs?)\\b";
    private static final String NUM = "(?<![\\d.])(\\d{1,2})(?![\\d.])";
    private static final Pattern RANGE = Pattern.compile(NUM + "\\s*(?:-|–|—|to)\\s*" + NUM + "\\s*\\+?" + YEARS);
    private static final Pattern PLUS = Pattern.compile(NUM + "\\s*\\+" + YEARS);
    private static final Pattern AT_LEAST = Pattern.compile("(?:minimum|min\\.?|at least|atleast|more than)\\s*(?:of\\s*)?" + NUM + YEARS);
    private static final Pattern PLAIN = Pattern.compile(NUM + YEARS + "\\s*(?:of\\s+)?(?:relevant\\s+|hands-on\\s+|professional\\s+|work\\s+)?(?:experience|exp)\\b");
    private static final Pattern FRESHER = Pattern.compile("\\b(?:freshers?|no experience required|0 experience)\\b");

    /** Words right after "N years" that mean the company's age, not the candidate's experience. */
    private static final Pattern COMPANY_AGE_AFTER = Pattern.compile("^\\s*(?:of\\s+)?(?:continuous\\s+|consistent\\s+|uninterrupted\\s+)?"
            + "(?:profitab|history|legacy|excellence|existence|heritage|business|service|serving|operation|innovation|growth|trust"
            + "|success|presence|leadership|journey|track record|in business|in the industry|in the market|old|anniversary|of being)");
    /** Words right before "N years" that mean the company's age. */
    private static final Pattern COMPANY_AGE_BEFORE = Pattern.compile("(?:since|for over|for the (?:last|past)|established|founded|celebrating|over the (?:last|past))\\s*$");

    private static final int MAX_MIN_YEARS = 15;
    private static final int MAX_YEARS = 20;

    private ExperienceParser() {
    }

    record Experience(Integer min, Integer max) {
        static final Experience UNKNOWN = new Experience(null, null);
    }

    static Experience parse(String title, String description) {
        String text = ((title == null ? "" : title) + "\n" + (description == null ? "" : description)).toLowerCase(Locale.ROOT);
        if (text.isBlank()) return Experience.UNKNOWN;

        Experience found = first(RANGE, text, m -> {
            int min = Integer.parseInt(m.group(1));
            int max = Integer.parseInt(m.group(2));
            return min <= max && min <= MAX_MIN_YEARS && max <= MAX_YEARS ? new Experience(min, max) : null;
        });
        if (found == null) found = first(PLUS, text, m -> atLeast(m.group(1)));
        if (found == null) found = first(AT_LEAST, text, m -> atLeast(m.group(1)));
        if (found == null) found = first(PLAIN, text, m -> {
            int years = Integer.parseInt(m.group(1));
            if (years > MAX_MIN_YEARS) return null;
            return years == 0 ? new Experience(0, 0) : new Experience(years, null);
        });
        if (found != null) return found;
        return FRESHER.matcher(text).find() ? new Experience(0, 0) : Experience.UNKNOWN;
    }

    private static Experience atLeast(String number) {
        int years = Integer.parseInt(number);
        return years <= MAX_MIN_YEARS ? new Experience(years, null) : null;
    }

    /** The first match that is not about the company's age and gives a sensible value. */
    private static Experience first(Pattern pattern, String text, Function<Matcher, Experience> read) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            if (isCompanyAge(text, m.start(), m.end())) continue;
            Experience e = read.apply(m);
            if (e != null) return e;
        }
        return null;
    }

    static boolean isCompanyAge(String text, int start, int end) {
        String after = text.substring(end, Math.min(text.length(), end + 40));
        String before = text.substring(Math.max(0, start - 25), start);
        return COMPANY_AGE_AFTER.matcher(after).find() || COMPANY_AGE_BEFORE.matcher(before).find();
    }
}
