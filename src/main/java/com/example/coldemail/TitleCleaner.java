package com.example.coldemail;

import java.util.regex.Pattern;

/**
 * Turns messy job titles into something fit for a subject line:
 * "PwC Gurugram Hiring Java Developer | Freshers Eligible" becomes "Java Developer".
 */
final class TitleCleaner {

    private static final Pattern ROLE = Pattern.compile("(?i)\\b(developer|engineer|intern|internship|trainee|programmer|analyst|sde|architect|lead)\\b");
    private static final Pattern UP_TO_HIRING = Pattern.compile("(?i)^.*?\\b(?:we\\s*'?re\\s+|we\\s+are\\s+|now\\s+)?hiring\\b\\s*(?:for\\s+)?[:\\-–]?\\s*");
    private static final int MAX = 60;

    private TitleCleaner() {
    }

    static String clean(String title) {
        if (title == null || title.isBlank()) return "open";
        String t = title.replace('_', ' ');
        String chosen = null;
        for (String part : t.split("\\|")) {
            if (ROLE.matcher(part).find()) {
                chosen = part;
                break;
            }
        }
        if (chosen == null) chosen = t.split("\\|")[0];
        String c = UP_TO_HIRING.matcher(chosen).replaceFirst("");
        c = c.replaceFirst("^(?i)IN\\s+", "").replaceAll("\\s+", " ").trim();
        if (c.isEmpty()) c = chosen.replaceAll("\\s+", " ").trim();
        if (c.length() > MAX) {
            int cut = c.lastIndexOf(' ', MAX);
            c = c.substring(0, cut > 20 ? cut : MAX).trim();
        }
        return c.isEmpty() ? "open" : c;
    }
}
