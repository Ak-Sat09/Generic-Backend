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
            new ContactController(new CompanySearch(store), store, emails -> Map.of("hr@wipro.com", java.util.Set.of("RESUME")), props,
                    Clock.fixed(NOW, ZoneOffset.UTC));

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

    @Test
    void listsTheFailedPeopleBehindTheNumber() {
        EmailContact c = new EmailContact();
        c.setEmail("prerna.goyal@wipro.com");
        c.setCompanyName("Wipro");
        c.setStatus(ContactStatus.FAILED);
        c.setFailReason("BLOCKED");
        c.setFailCode("550 5.4.1");
        when(store.contactsSince(NOW.minus(Duration.ofHours(24)), ContactStore.ActivityGroup.FAILED, ContactController.LIST_LIMIT))
                .thenReturn(java.util.List.of(c));

        Map<String, Object> body = controller.activityList("secret", 24, "Failed").getBody();

        assertThat(body).containsEntry("count", 1).containsEntry("type", "failed");
        @SuppressWarnings("unchecked")
        Map<String, Object> row = ((java.util.List<Map<String, Object>>) body.get("contacts")).get(0);
        assertThat(row).containsEntry("email", "prerna.goyal@wipro.com").containsEntry("companyName", "Wipro")
                .containsEntry("status", "FAILED").containsEntry("failReason", "BLOCKED").containsEntry("failCode", "550 5.4.1");
    }

    @Test
    void listsCompaniesAndRejectsUnknownTypes() {
        when(store.companiesSince(NOW.minus(Duration.ofHours(168)), ContactController.LIST_LIMIT))
                .thenReturn(java.util.List.of(new ContactStore.CompanyActivity("Genpact", 3)));

        assertThat(controller.activityList("secret", 168, "companies").getBody()).containsEntry("count", 1);
        assertThatThrownBy(() -> controller.activityList("secret", 24, "everything")).isInstanceOf(OutreachException.class);
        assertThatThrownBy(() -> controller.activityList("wrong", 24, "sent")).isInstanceOf(OutreachException.class);
    }

    @Test
    void listsEveryoneAtOneCompany() {
        EmailContact a = new EmailContact();
        a.setEmail("hr@wipro.com");
        a.setCompanyName("Wipro");
        a.setStatus(ContactStatus.SENT);
        a.setSentCount(2);
        when(store.contactsOfCompany("Wipro", ContactController.LIST_LIMIT)).thenReturn(java.util.List.of(a));

        Map<String, Object> body = controller.company("secret", "Wipro").getBody();

        assertThat(body).containsEntry("companyName", "Wipro").containsEntry("count", 1);
        @SuppressWarnings("unchecked")
        Map<String, Object> row = ((java.util.List<Map<String, Object>>) body.get("contacts")).get(0);
        assertThat(row).containsEntry("email", "hr@wipro.com").containsEntry("status", "SENT").containsEntry("sentCount", 2)
                .containsEntry("clicked", java.util.Set.of("RESUME"));
        assertThatThrownBy(() -> controller.company("secret", " ")).isInstanceOf(OutreachException.class);
        assertThatThrownBy(() -> controller.company("wrong", "Wipro")).isInstanceOf(OutreachException.class);
    }
}
