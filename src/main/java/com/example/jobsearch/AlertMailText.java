package com.example.jobsearch;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a mail's HTML into short text lines, in reading order. Each link becomes its own line starting with
 * {@link #LINK}, so a parser can see which text belongs to which job link. No HTML library needed.
 */
final class AlertMailText {

    static final String LINK = "\u0000link:";
    private static final int MAX_HTML = 600_000;
    private static final int MAX_LINE = 400;

    private static final Pattern HIDDEN = Pattern.compile("(?is)<(style|head|script|title)\\b[^>]*>.*?</\\1\\s*>");
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b[^>]*?\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')[^>]*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#\\d{1,7}|[a-zA-Z]{2,8});");
    private static final Pattern INVISIBLE = Pattern.compile("[\\u200B-\\u200F\\u034F\\uFEFF\\u00AD\\u2060\\u2028\\u2029]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private AlertMailText() {
    }

    static List<String> htmlLines(String html) {
        List<String> lines = new ArrayList<>();
        if (html == null) return lines;
        String h = html.length() > MAX_HTML ? html.substring(0, MAX_HTML) : html;
        h = COMMENT.matcher(h).replaceAll(" ");
        h = HIDDEN.matcher(h).replaceAll(" ");
        Matcher a = ANCHOR.matcher(h);
        StringBuilder sb = new StringBuilder(h.length());
        while (a.find()) {
            String href = a.group(1) != null ? a.group(1) : a.group(2);
            a.appendReplacement(sb, Matcher.quoteReplacement("\n" + LINK + unescape(href).trim() + "\n"));
        }
        a.appendTail(sb);
        String text = TAG.matcher(sb).replaceAll("\n");
        for (String raw : text.split("\n")) {
            if (raw.startsWith(LINK)) {
                lines.add(raw);
                continue;
            }
            String line = clean(unescape(raw));
            if (!line.isEmpty()) lines.add(line);
        }
        return lines;
    }

    static List<String> plainLines(String plain) {
        List<String> lines = new ArrayList<>();
        if (plain == null) return lines;
        for (String raw : plain.split("\\r?\\n")) {
            String line = clean(raw);
            if (!line.isEmpty()) lines.add(line);
        }
        return lines;
    }

    /** Decodes a link (tracking redirects like Hirist's wrap the real link URL-encoded). */
    static String decodeLink(String link) {
        try {
            return URLDecoder.decode(link.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return link;
        }
    }

    private static String clean(String raw) {
        String line = INVISIBLE.matcher(raw.replace('\u00A0', ' ')).replaceAll("");
        line = SPACES.matcher(line).replaceAll(" ").trim();
        return line.length() > MAX_LINE ? line.substring(0, MAX_LINE) : line;
    }

    static String unescape(String s) {
        if (s == null || s.indexOf('&') < 0) return s;
        Matcher m = ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder(s.length());
        while (m.find()) {
            String e = m.group(1);
            String r;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) r = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                else if (e.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(e.substring(1))));
                else r = switch (e) {
                    case "amp" -> "&";
                    case "lt" -> "<";
                    case "gt" -> ">";
                    case "quot" -> "\"";
                    case "apos" -> "'";
                    case "nbsp" -> " ";
                    case "rsquo", "lsquo" -> "'";
                    case "ldquo", "rdquo" -> "\"";
                    case "ndash" -> "–";
                    case "mdash" -> "—";
                    case "middot" -> "·";
                    case "bull" -> "•";
                    case "hellip" -> "…";
                    case "rarr" -> "→";
                    case "copy" -> "©";
                    case "star" -> "★";
                    case "zwnj", "zwj", "shy" -> "";
                    default -> m.group();
                };
            } catch (IllegalArgumentException ex) {
                r = m.group();
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
