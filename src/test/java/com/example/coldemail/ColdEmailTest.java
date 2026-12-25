package com.example.coldemail;

import com.example.emailoutreach.contact.ContactStatus;
import com.example.emailoutreach.contact.ContactStore;
import com.example.emailoutreach.contact.EmailContact;
import com.example.jobsearch.ColdEmailJobs;
import com.example.jobsearch.Job;
import com.example.jobsearch.JobFit;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ColdEmailTest {

    private static final Instant NOW = Instant.parse("2026-12-26T03:30:00Z"); // 9 AM India time
    private static final ColdEmailProperties PROPS = new ColdEmailProperties(true, null, null, null, null, Duration.ZERO, null,
            "Anmol Mehla", "+91 90000 00000", null, null,
            new ColdEmailProperties.Links("https://chronicle09.vercel.app/blogs", "https://coupon-voucher-service-frontend.vercel.app",
                    "https://drive.google.com/file/d/x/view", "https://www.linkedin.com/in/anmehla09", "https://github.com/Ak-Sat09"));

    // ── greeting ────────────────────────────────────────────────────────────

    @Test
    void greetsPeopleByNameAndInboxesWithJustHi() {
        assertThat(Greeting.forEmail("kumud@theifoa.com")).isEqualTo("Hi Kumud,");
        assertThat(Greeting.forEmail("rahul.sharma@x.com")).isEqualTo("Hi Rahul,");
        assertThat(Greeting.forEmail("harshitha.j@ansr.com")).isEqualTo("Hi Harshitha,");
        assertThat(Greeting.forEmail("hr@kenresearch.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("careers@codemateai.dev")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("hrteam@codiasticsoft.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("shahnaina745@gmail.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("avantikagiri.hr876@webkul.in")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("recruiter@sbshr.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("team@mixdorm.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("collabs.njnehajain@gmail.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("dshiringdrive@gmail.com")).isEqualTo("Hi,");
        assertThat(Greeting.forEmail("manojprasaathc@softeon.com")).isEqualTo("Hi,"); // too long to be a first name
        assertThat(Greeting.forEmail("al@x.com")).isEqualTo("Hi,");
    }

    // ── titles ──────────────────────────────────────────────────────────────

    @Test
    void cleansMessyTitles() {
        assertThat(TitleCleaner.clean("PwC Gurugram Hiring Java Developer | Freshers Eligible")).isEqualTo("Java Developer");
        assertThat(TitleCleaner.clean("Hiring | Senior Full Stack Developer (Python + React JS)| Experience: 6–8 Years| Gurgaon"))
                .isEqualTo("Senior Full Stack Developer (Python + React JS)");
        assertThat(TitleCleaner.clean("IN_Specialist 3_Java Developer_SAP_Advisory_Gurgaon")).isEqualTo("Specialist 3 Java Developer SAP Advisory Gurgaon");
        assertThat(TitleCleaner.clean("Java Developer – Microservices")).isEqualTo("Java Developer – Microservices");
        assertThat(TitleCleaner.clean(null)).isEqualTo("open");
        assertThat(TitleCleaner.clean("A".repeat(100)).length()).isLessThanOrEqualTo(60);
    }

    // ── help inboxes ────────────────────────────────────────────────────────

    @Test
    void skipsAccommodationAndPrivacyInboxes() {
        String text = "Apply on our site. For disability accommodation during hiring, email UKGCareers@ukg.com. "
                + "Send your CV to kumud@theifoa.com";
        assertThat(RecipientFilter.hiringEmails(List.of("ukgcareers@ukg.com", "kumud@theifoa.com"), text))
                .containsExactly("kumud@theifoa.com");
        String ukg = "Understanding of AI tools.\nFor individuals with disabilities that need additional assistance at any point in the "
                + "application and interview process, please email UKGCareers@ukg.com";
        assertThat(RecipientFilter.hiringEmails(List.of("ukgcareers@ukg.com"), ukg)).isEmpty();
        String alight = "If reasonable accommodation is needed, please contact alightcareers@alight.com .";
        assertThat(RecipientFilter.hiringEmails(List.of("alightcareers@alight.com"), alight)).isEmpty();
    }

    // ── composing ───────────────────────────────────────────────────────────

    @Test
    void exactMatchJobGetsTemplateOneWithTrackedLinks() {
        FakeLinks links = new FakeLinks();
        ColdEmailComposer composer = new ColdEmailComposer(PROPS, new LinkTracker(links, PROPS, Clock.fixed(NOW, ZoneOffset.UTC)));
        Job job = job("j1", "PwC Gurugram Hiring Java Developer | Freshers Eligible", "PwC", JobFit.MATCH, "hr@pwc.com");

        ColdEmailComposer.Email email = composer.compose(job, "hr@pwc.com", "anmolmehla4@gmail.com", true);

        assertThat(email.template()).isEqualTo(ColdEmailComposer.Template.MATCH);
        assertThat(email.subject()).isEqualTo("Java Backend Developer for the Java Developer role at PwC");
        assertThat(email.html()).contains("Hi,").contains("<b>Java Developer</b>").contains("Times Internet")
                .contains("https://chronicle09.vercel.app/r/c").contains("https://chronicle09.vercel.app/r/p")
                .contains("+91 90000 00000 | anmolmehla4@gmail.com").doesNotContain("{{");
        assertThat(email.text()).contains("Job link: https://jobs.example/j1").contains("Would you be open to a quick chat?");
        assertThat(links.links).hasSize(5).allSatisfy(l -> assertThat(l.email()).isEqualTo("hr@pwc.com"));
        assertThat(links.links).extracting(LinkStore.TrackedLink::link).containsExactlyInAnyOrder(LinkType.values());
    }

    @Test
    void seniorJobGetsTheAskTemplateAndDryRunSavesNoLinks() {
        FakeLinks links = new FakeLinks();
        ColdEmailComposer composer = new ColdEmailComposer(PROPS, new LinkTracker(links, PROPS, Clock.fixed(NOW, ZoneOffset.UTC)));
        Job job = job("j2", "Full Stack Developer – Technical Lead", "IFOA", JobFit.TOO_SENIOR, "kumud@theifoa.com");

        ColdEmailComposer.Email email = composer.compose(job, "kumud@theifoa.com", null, false);

        assertThat(email.template()).isEqualTo(ColdEmailComposer.Template.ASK);
        assertThat(email.subject()).isEqualTo("Junior backend roles at IFOA?");
        assertThat(email.html()).contains("Hi Kumud,").contains("junior Java backend roles")
                .contains("https://coupon-voucher-service-frontend.vercel.app");
        assertThat(links.links).isEmpty();
    }

    @Test
    void valuesAreEscaped() {
        ColdEmailComposer composer = new ColdEmailComposer(PROPS, new LinkTracker(new FakeLinks(), PROPS, Clock.fixed(NOW, ZoneOffset.UTC)));
        Job job = job("j3", "<script>x</script> Developer", "A&B", JobFit.CHECK, "hr@ab.com");
        assertThat(composer.compose(job, "hr@ab.com", null, false).html()).doesNotContain("<script>").contains("A&amp;B");
    }

    // ── the run ─────────────────────────────────────────────────────────────

    @Test
    void sendsOncePerPersonSkipsFailedRepliedAndRecentAndRecordsEverything() {
        ColdEmailJobs jobs = mock(ColdEmailJobs.class);
        ContactStore contacts = mock(ContactStore.class);
        FakeMail mail = new FakeMail();
        Job a = job("a", "Java Fresher", "Acme", JobFit.MATCH, "kumud@acme.in", "failed@acme.in", "replied@acme.in", "recent@acme.in");
        Job b = job("b", "Java Developer", "Acme", JobFit.CHECK, "kumud@acme.in", "old@acme.in");
        when(jobs.candidates(NOW.minus(Duration.ofHours(24)))).thenReturn(List.of(b, a));
        Map<String, EmailContact> known = new HashMap<>();
        known.put("failed@acme.in", contact("failed@acme.in", ContactStatus.FAILED, null));
        known.put("replied@acme.in", contact("replied@acme.in", ContactStatus.RESPONDED, null));
        known.put("recent@acme.in", contact("recent@acme.in", ContactStatus.SENT, NOW.minus(Duration.ofDays(3))));
        known.put("old@acme.in", contact("old@acme.in", ContactStatus.SENT, NOW.minus(Duration.ofDays(10))));
        when(contacts.findByEmails(any())).thenReturn(known);

        ColdEmailService.Report report = service(jobs, contacts, mail).run(false);

        assertThat(mail.sent).extracting(ColdEmailComposer.Email::to).containsExactly("kumud@acme.in", "old@acme.in");
        assertThat(mail.sent.get(0).template()).isEqualTo(ColdEmailComposer.Template.MATCH); // MATCH job goes first
        assertThat(report.sent()).isEqualTo(2);
        assertThat(report.entries()).filteredOn(e -> e.status().equals("SKIPPED")).extracting(ColdEmailService.Entry::reason)
                .anyMatch(r -> r.startsWith("earlier email failed"))
                .contains("already replied", "emailed in the last 7 days", "already emailed in this run");
        verify(contacts).markSent(eq("kumud@acme.in"), eq("Acme"), any());
        verify(contacts).markSent(eq("old@acme.in"), eq("Acme"), any());
        verify(jobs).markEmailed(eq("a"), eq(List.of("kumud@acme.in")), any());
        verify(jobs).markEmailed(eq("b"), eq(List.of("old@acme.in")), any());
    }

    @Test
    void dryRunSendsAndChangesNothing() {
        ColdEmailJobs jobs = mock(ColdEmailJobs.class);
        ContactStore contacts = mock(ContactStore.class);
        FakeMail mail = new FakeMail();
        when(jobs.candidates(any())).thenReturn(List.of(job("a", "Java Fresher", "Acme", JobFit.MATCH, "kumud@acme.in")));
        when(contacts.findByEmails(any())).thenReturn(Map.of());

        ColdEmailService.Report report = service(jobs, contacts, mail).run(true);

        assertThat(report.entries()).extracting(ColdEmailService.Entry::status).containsExactly("WOULD_SEND");
        assertThat(mail.sent).isEmpty();
        verify(contacts, never()).markSent(any(), any(), any());
        verify(jobs, never()).markEmailed(any(), anyList(), any());
    }

    @Test
    void failedSendIsNotRecordedAsSent() {
        ColdEmailJobs jobs = mock(ColdEmailJobs.class);
        ContactStore contacts = mock(ContactStore.class);
        FakeMail mail = new FakeMail();
        mail.failFor = "bad@acme.in";
        when(jobs.candidates(any())).thenReturn(List.of(job("a", "Java Fresher", "Acme", JobFit.MATCH, "bad@acme.in")));
        when(contacts.findByEmails(any())).thenReturn(Map.of());

        ColdEmailService.Report report = service(jobs, contacts, mail).run(false);

        assertThat(report.entries()).extracting(ColdEmailService.Entry::status).containsExactly("FAILED");
        verify(contacts, never()).markSent(any(), any(), any());
        verify(jobs, never()).markEmailed(any(), anyList(), any());
    }

    @Test
    void noGmailMeansNothingIsSent() {
        ColdEmailJobs jobs = mock(ColdEmailJobs.class);
        FakeMail mail = new FakeMail();
        mail.sender = null;
        ColdEmailService.Report report = service(jobs, mock(ContactStore.class), mail).run(false);
        assertThat(report.sent()).isZero();
        assertThat(report.entries().get(0).reason()).contains("Gmail is not set up");
        verify(jobs, never()).candidates(any());
    }

    // ── click tracking ──────────────────────────────────────────────────────

    @Test
    void clicksAreSavedAndEarlyOrScannerClicksAreMarkedAsBots() {
        FakeLinks links = new FakeLinks();
        MovableClock clock = new MovableClock(NOW);
        LinkTracker tracker = new LinkTracker(links, PROPS, clock);
        String url = tracker.trackedUrl(LinkType.RESUME, "kumud@theifoa.com", "IFOA", "j2", true);
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(token).startsWith("r").hasSize(10);

        assertThat(tracker.click(token, "Mozilla/5.0 (Windows NT 10.0)")).contains("https://drive.google.com/file/d/x/view");
        clock.now = NOW.plus(Duration.ofMinutes(30));
        tracker.click(token, "Mozilla/5.0 (Windows NT 10.0)");
        tracker.click(token, "Mimecast-Scanner/1.0");

        assertThat(links.clicks).extracting(LinkStore.LinkClick::suspectedBot).containsExactly(true, false, true);
        assertThat(links.clicks.get(1).email()).isEqualTo("kumud@theifoa.com");
        assertThat(links.clicks.get(1).link()).isEqualTo(LinkType.RESUME);
        assertThat(tracker.click("rNOTATOKEN", "x")).isEmpty();
        assertThat(tracker.click("../../etc", "x")).isEmpty();
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static ColdEmailService service(ColdEmailJobs jobs, ContactStore contacts, FakeMail mail) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ColdEmailComposer composer = new ColdEmailComposer(PROPS, new LinkTracker(new FakeLinks(), PROPS, clock));
        return new ColdEmailService(jobs, contacts, composer, mail, PROPS, clock, ms -> { });
    }

    private static Job job(String id, String title, String company, JobFit fit, String... emails) {
        Job j = new Job();
        j.setId(id);
        j.setTitle(title);
        j.setCompanyName(company);
        j.setFit(fit);
        j.setFitRank(fit.rank());
        j.setJavaJob(true);
        j.setApplyLink("https://jobs.example/" + id);
        j.setEmails(new ArrayList<>(List.of(emails)));
        j.setDescription("Send your CV to " + String.join(", ", emails));
        j.setSavedAt(NOW.minus(Duration.ofHours(2)));
        return j;
    }

    private static EmailContact contact(String email, ContactStatus status, Instant lastSentAt) {
        EmailContact c = new EmailContact();
        c.setEmail(email);
        c.setStatus(status);
        c.setLastSentAt(lastSentAt);
        if (status == ContactStatus.FAILED) c.setFailReason("NOT_FOUND");
        return c;
    }

    static class FakeMail implements MailOut {
        String sender = "anmolmehla4@gmail.com";
        String failFor;
        final List<ColdEmailComposer.Email> sent = new ArrayList<>();

        @Override
        public String senderAddress() {
            return sender;
        }

        @Override
        public void send(ColdEmailComposer.Email email) {
            if (email.to().equals(failFor)) throw new IllegalStateException("550 5.1.1 not found");
            sent.add(email);
        }
    }

    static class FakeLinks implements LinkStore {
        final List<TrackedLink> links = new ArrayList<>();
        final List<LinkClick> clicks = new ArrayList<>();

        @Override
        public void saveLink(TrackedLink link) {
            links.add(link);
        }

        @Override
        public Optional<TrackedLink> findLink(String token) {
            return links.stream().filter(l -> l.token().equals(token)).findFirst();
        }

        @Override
        public void saveClick(LinkClick click) {
            clicks.add(click);
        }
    }

    static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
