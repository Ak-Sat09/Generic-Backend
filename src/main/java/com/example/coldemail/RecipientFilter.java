package com.example.coldemail;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Which of a job's emails are worth writing to. An address written next to "accommodation",
 * "disability" or "privacy" is a help inbox, not a hiring contact (for example "for disability
 * support, email careers@...").
 */
final class RecipientFilter {

    private static final Pattern HELP_INBOX_WORDS = Pattern.compile("accommodat|disabilit|privacy|accessibilit|reasonable adjustment");
    private static final int BACK = 300;
    private static final int AHEAD = 150;

    private RecipientFilter() {
    }

    static List<String> hiringEmails(List<String> emails, String description) {
        List<String> keep = new ArrayList<>();
        if (emails == null) return keep;
        String text = description == null ? "" : description.toLowerCase(Locale.ROOT);
        for (String email : emails) {
            String e = email.toLowerCase(Locale.ROOT);
            if (!isHelpInbox(e, text)) keep.add(e);
        }
        return keep;
    }

    /** True when the sentence the address is written in talks about accommodation, disability or privacy. */
    static boolean isHelpInbox(String email, String lowerText) {
        int at = lowerText.indexOf(email);
        while (at >= 0) {
            if (HELP_INBOX_WORDS.matcher(sentenceAround(lowerText, at, at + email.length())).find()) return true;
            at = lowerText.indexOf(email, at + 1);
        }
        return false;
    }

    /** From the previous line break or ". " (at most 300 characters back) to the next one (at most 150 ahead). */
    static String sentenceAround(String text, int from, int to) {
        int start = Math.max(0, from - BACK);
        int lastBreak = Math.max(text.lastIndexOf('\n', from - 1), text.lastIndexOf(". ", from - 1) + 1);
        if (lastBreak > start) start = lastBreak;
        int end = Math.min(text.length(), to + AHEAD);
        int nextLine = text.indexOf('\n', to);
        int nextStop = text.indexOf(". ", to);
        if (nextLine >= 0 && nextLine < end) end = nextLine;
        if (nextStop >= 0 && nextStop < end) end = nextStop;
        return text.substring(start, end);
    }
}
