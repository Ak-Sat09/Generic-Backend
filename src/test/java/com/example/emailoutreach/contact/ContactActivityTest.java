package com.example.emailoutreach.contact;

import com.example.emailoutreach.EmailOutreachProperties;
import com.example.emailoutreach.template.OutreachException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContactActivityTest {

    private static final Instant NOW = Instant.parse("2026-12-23T13:00:00Z");

    private final ContactStore store = mock(ContactStore.class);
    private final EmailOutreachProperties props = new EmailOutreachProperties("email_outreach", null, null, null, "secret");
    private final ContactController controller =
            new ContactController(new CompanySearch(store), store, props, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void lastTwentyFourHoursByDefault() {
        when(store.activitySince(NOW.minus(Duration.ofHours(24)))).thenReturn(new ContactStore.Activity(30, 27, 3, 2, 18));

        Map<String, Object> body = controller.activity("secret", 24).getBody();

        assertThat(body).containsEntry("sent", 30L).containsEntry("delivered", 27L).containsEntry("failed", 3L)
                .containsEntry("replied", 2L).containsEntry("companies", 18L).containsEntry("hours", 24);
    }

    @Test
    void windowIsKeptBetweenOneHourAndThirtyDays() {
        when(store.activitySince(org.mockito.ArgumentMatchers.any())).thenReturn(new ContactStore.Activity(0, 0, 0, 0, 0));

        assertThat(controller.activity("secret", 99999).getBody()).containsEntry("hours", 720);
        assertThat(controller.activity("secret", 0).getBody()).containsEntry("hours", 1);
        verify(store).activitySince(NOW.minus(Duration.ofHours(720)));
    }

    @Test
    void needsTheKey() {
        assertThatThrownBy(() -> controller.activity("wrong", 24)).isInstanceOf(OutreachException.class);
        assertThatThrownBy(() -> controller.activity(null, 24)).isInstanceOf(OutreachException.class);
    }
}
