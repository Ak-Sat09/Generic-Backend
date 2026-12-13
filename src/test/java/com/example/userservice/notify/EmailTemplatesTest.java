package com.example.userservice.notify;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailTemplatesTest {

    private static final Map<String, String> ALL = Map.of(
            "name", "Priya", "link", "https://chronicle09.vercel.app/x?a=1&b=2", "code", "482913", "minutes", "10",
            "author", "Anmol", "story_title", "Learn OS", "role", "edit", "requester", "Rahul", "requester_email", "r@x.com");

    @Test
    void everyTemplateFillsCompletely() {
        for (String t : new String[]{"verify", "reset", "code", "invite", "granted", "request", "approved", "declined", "bt-code"}) {
            String html = EmailTemplates.render(t, ALL);
            assertThat(html).as(t).startsWith("<!DOCTYPE html>").doesNotContain("{{");
        }
    }

    @Test
    void valuesAreEscapedSoTitlesCannotInjectHtml() {
        String html = EmailTemplates.render("approved", Map.of("story_title", "<script>alert(1)</script>", "link", "https://a.b/?x=1&y=2"));

        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;").contains("x=1&amp;y=2");
    }

    @Test
    void missingValueFailsInsteadOfSendingPlaceholders() {
        assertThatThrownBy(() -> EmailTemplates.render("reset", Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
