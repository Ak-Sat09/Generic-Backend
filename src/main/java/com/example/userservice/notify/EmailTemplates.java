package com.example.userservice.notify;

import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the HTML emails in {@code resources/email-templates}. Each {@code {{name}}} is replaced with
 * the HTML-escaped value, so a story title or name can never inject markup into an email.
 * A placeholder without a value is a bug, so it fails loudly instead of sending "{{link}}".
 */
public final class EmailTemplates {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private EmailTemplates() {
    }

    public static String render(String template, Map<String, String> values) {
        String source = CACHE.computeIfAbsent(template, EmailTemplates::load);
        Matcher m = PLACEHOLDER.matcher(source);
        StringBuilder out = new StringBuilder(source.length() + 256);
        while (m.find()) {
            String value = values.get(m.group(1));
            if (value == null) {
                throw new IllegalArgumentException("Email template '" + template + "' needs a value for " + m.group(1));
            }
            m.appendReplacement(out, Matcher.quoteReplacement(HtmlUtils.htmlEscape(value)));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String load(String template) {
        try (InputStream in = new ClassPathResource("email-templates/" + template + ".html").getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing email template " + template, e);
        }
    }
}
