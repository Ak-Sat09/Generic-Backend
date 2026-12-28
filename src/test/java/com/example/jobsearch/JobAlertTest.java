package com.example.jobsearch;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Job alert mails, with small mails laid out like the real Hirist, Indeed, Glassdoor, LinkedIn and Naukri ones. */
class JobAlertTest {

    private static final Instant RECEIVED = Instant.parse("2026-12-24T10:58:46Z");
    private static final Instant NOW = Instant.parse("2026-12-25T01:30:00Z"); // 7 AM India time

    static final String HIRIST = """
            <html><head><style>.x{color:red}</style></head><body>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fhirist.onelink.me%2FZ1Mi/1/abc">Get App</a>
            <p>Hi Anmol,</p><p>Jobs recommended for you</p>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fwww.hirist.com%2Fj%2Ffull-stack-developer-javascript-0-1-yrs-1686083%3Fref=ep_ev%26utm_source=email/1/x"><img alt="company_logo"></a>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fwww.hirist.com%2Fj%2Ffull-stack-developer-javascript-0-1-yrs-1686083%3Fref=ep_ev%26utm_source=email/1/x">
              <div>Full Stack Developer</div><div>Peoplite &nbsp;&middot;&nbsp; 0-1 Yrs &nbsp;&middot;&nbsp; Anywhere in India/Multiple Locations</div></a>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fwww.hirist.com%2Fj%2Ffull-stack-engineer-javaspring-boot-1685819%3Fref=ep_ev/1/y">
              <div>Full Stack Engineer</div><div>IntraEdge · 3-5 Yrs · Gurgaon/Gurugram</div></a>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fwww.hirist.com%2Fj%2Fsoftware-developer-full-stack-1686154%3Fref=ep_ev/1/z">
              <div>Software Developer</div><div>TekPillar · 2-10 Yrs · Remote</div></a>
            <a href="https://postoffice.hirist.com/CL0/https:%2F%2Fwww.hirist.com%2Fjobfeed%2F/1/w">See All Matching Jobs &rarr;</a>
            <p>Sent by hirist.com | Noida</p></body></html>
            """;

    static final String INDEED_HTML = """
            <table><tr><td>14 new java developer fresher vacancies</td></tr>
            <tr><td><a href="https://in.indeed.com/rc/clk/dl?jk=6c3fa2522756e1ff&amp;from=ja&amp;qd=abc">
              <h2>Java Developer Intern</h2><span>Study Palace Hub Pvt. Ltd.</span><span>North District, Delhi</span>
              <span>&#8377;5,000 - &#8377;8,000 a month</span><span>Easily apply</span><span>Just posted</span></a></td></tr>
            <tr><td><a href="https://in.indeed.com/rc/clk/dl?jk=ae269c201ebd8aea&amp;from=ja">
              <h2>SQL Server Developer (Fresher)</h2><span>TekFriday</span><span>Hyderabad, Telangana</span><span>2 days ago</span></a></td></tr>
            <tr><td><a href="https://in.indeed.com/legal">Privacy</a></td></tr></table>
            """;

    static final String INDEED_TEXT = """
            Java Developer Intern
            Study Palace Hub Pvt. Ltd. - North District, Delhi
            ₹5,000 - ₹8,000 a month
            Easily apply
            Assist in developing and maintaining Java-based applications. Work with Core Java and OOP concepts.
            Just posted
            https://in.indeed.com/rc/clk/dl?jk=6c3fa2522756e1ff&from=ja&qd=abc
            SQL Server Developer (Fresher)
            TekFriday - Hyderabad, Telangana
            The ideal candidate should have a basic understanding of database concepts and SQL. Mail hr@tekfriday.com
            2 days ago
            https://in.indeed.com/rc/clk/dl?jk=ae269c201ebd8aea&from=ja
            """;

    static final String GLASSDOOR = """
            <div>Job alert: Software Developer</div><div>Gurgaon, Haryana</div>
            <a href="https://www.glassdoor.co.in/partner/jobListing.htm?pos=101&amp;ao=1&amp;jobListingId=1010350646362&amp;t=JA">
              <p>Siemens</p><p>4.1 &#9733;</p><p>Software Engineer Associate</p><p>Noida</p><p>&#8377;6L - &#8377;10L (Glassdoor Est.)</p><p>3d</p></a>
            <a href="https://www.glassdoor.co.in/partner/jobListing.htm?pos=102&amp;jobListingId=1010347205739">
              <p>Rohde &amp; Schwarz</p><p>Software Development Engineer Java</p><p>Delhi</p><p>Easy Apply</p><p>6d</p></a>
            <a href="https://www.glassdoor.co.in/member/profile/emailSettings">Manage alerts</a>
            """;

    static final String LINKEDIN = """
            <a href="https://www.linkedin.com/comm/jobs/view/4123456789/?trackingId=abc">
              <td>Java Backend Developer</td><td>Acme Software &middot; Noida, Uttar Pradesh, India</td><td>Actively recruiting</td></a>
            <a href="https://www.linkedin.com/comm/jobs/view/4123456790/?trk=x"><td>Senior Java Engineer</td><td>Globex &middot; Austin, TX</td></a>
            <a href="https://www.linkedin.com/comm/jobs/search">See all jobs</a>
            """;

    static final String NAUKRI = """
            <a href="https://www.naukri.com/job-listings-java-developer-fresher-infotech-noida-0-to-1-years-241224500123?src=jobalert">
              <div>Java Developer Fresher</div><div>Infotech Solutions</div><div>0-1 Yrs</div><div>Noida</div><div>3-4 Lacs PA</div></a>
            <a href="https://www.naukri.com/mnjuser/profile">Update profile</a>
            """;

    static final String HONEYWELL = """
            <p>Hello Anmol,</p><p>We have new jobs that might interest you. Have a look.</p>
            <a href="https://ibqbjb.fa.ocs.oraclecloud.com/hcmRestApi/recruiting/hcmRecCmtTracking?uid=mt2.aaa">Scrum Master</a><br>
            <a href="https://ibqbjb.fa.ocs.oraclecloud.com/hcmRestApi/recruiting/hcmRecCmtTracking?uid=mt2.bbb">Sr Advanced Software Engr</a><br>
            <a href="https://ibqbjb.fa.ocs.oraclecloud.com/hcmRestApi/recruiting/hcmRecCmtTracking?uid=mt2.ccc">Advanced Software Engr</a><br>
            <a href="https://ibqbjb.fa.ocs.oraclecloud.com/hcmRestApi/recruiting/hcmRecCmtTracking?uid=mt2.ddd">Software Engr II</a>
            <p>You can also view all the jobs available at our company.</p>
            <a href="https://ibqbjb.fa.ocs.oraclecloud.com/hcmRestApi/recruiting/hcmRecCmtTracking?uid=mt2.eee">See all opportunities</a>
            <p>If you don't want these, click <a href="https://ibqbjb.fa.ocs.oraclecloud.com/x?uid=mt2.fff">unsubscribe</a>.</p>
            """;

    // ── parsing ─────────────────────────────────────────────────────────────

    @Test
    void readsACompanyCareersAlert() {
        JobAlertProperties.CompanySender honeywell = new JobAlertProperties.CompanySender("Honeywell.com", "Honeywell");
        List<AlertJob> jobs = CompanyAlertParser.parse(honeywell, HONEYWELL, RECEIVED);

        assertThat(jobs).extracting(AlertJob::title).containsExactly("Scrum Master", "Sr Advanced Software Engr", "Advanced Software Engr", "Software Engr II");
        assertThat(jobs).allSatisfy(j -> {
            assertThat(j.companyName()).isEqualTo("Honeywell");
            assertThat(j.link()).startsWith("https://ibqbjb.fa.ocs.oraclecloud.com/");
            assertThat(j.id()).startsWith("company-");
        });
        assertThat(CompanyAlertParser.parse(honeywell, HONEYWELL, RECEIVED)).extracting(AlertJob::id)
                .containsExactlyElementsOf(jobs.stream().map(AlertJob::id).toList()); // same mail twice: same ids

        Job job = JobAlertService.toJob(jobs.get(3), null, RECEIVED, NOW);
        assertThat(job.getSource()).isEqualTo("Honeywell");
        assertThat(job.getCountry()).isEqualTo("IN");
        assertThat(job.getDedupeKey()).isEqualTo("honeywell|software engr ii|");
    }

    @Test
    void readsHiristJobsWithCleanLinks() {
        List<AlertJob> jobs = AlertMailParser.parse(AlertPlatform.HIRIST, HIRIST, null, RECEIVED);

        assertThat(jobs).extracting(AlertJob::id).containsExactly("hirist-1686083", "hirist-1685819", "hirist-1686154");
        AlertJob first = jobs.get(0);
        assertThat(first.title()).isEqualTo("Full Stack Developer");
        assertThat(first.companyName()).isEqualTo("Peoplite");
        assertThat(first.experience()).isEqualTo("0-1 Yrs");
        assertThat(first.location()).isEqualTo("Anywhere in India/Multiple Locations");
        assertThat(first.link()).isEqualTo("https://www.hirist.tech/j/full-stack-developer-javascript-0-1-yrs-1686083");
        assertThat(jobs.get(2).location()).isEqualTo("Remote");
    }

    @Test
    void readsIndeedJobsWithSalaryAgeAndShortText() {
        List<AlertJob> jobs = AlertMailParser.parse(AlertPlatform.INDEED, INDEED_HTML, INDEED_TEXT, RECEIVED);

        assertThat(jobs).hasSize(2);
        AlertJob java = jobs.get(0);
        assertThat(java.id()).isEqualTo("indeed-6c3fa2522756e1ff");
        assertThat(java.link()).isEqualTo("https://in.indeed.com/viewjob?jk=6c3fa2522756e1ff");
        assertThat(java.title()).isEqualTo("Java Developer Intern");
        assertThat(java.companyName()).isEqualTo("Study Palace Hub Pvt. Ltd.");
        assertThat(java.location()).isEqualTo("North District, Delhi");
        assertThat(java.salary()).isEqualTo("₹5,000 - ₹8,000 a month");
        assertThat(java.postedAt()).isEqualTo(RECEIVED);
        assertThat(java.snippet()).startsWith("Assist in developing");
        assertThat(jobs.get(1).postedAt()).isEqualTo(RECEIVED.minus(Duration.ofDays(2)));
    }

    @Test
    void readsGlassdoorWhereTheCompanyComesFirst() {
        List<AlertJob> jobs = AlertMailParser.parse(AlertPlatform.GLASSDOOR, GLASSDOOR, null, RECEIVED);

        assertThat(jobs).hasSize(2);
        assertThat(jobs.get(0).companyName()).isEqualTo("Siemens");
        assertThat(jobs.get(0).title()).isEqualTo("Software Engineer Associate");
        assertThat(jobs.get(0).location()).isEqualTo("Noida");
        assertThat(jobs.get(0).salary()).isEqualTo("₹6L - ₹10L (Glassdoor Est.)");
        assertThat(jobs.get(0).postedAt()).isEqualTo(RECEIVED.minus(Duration.ofDays(3)));
        assertThat(jobs.get(1).companyName()).isEqualTo("Rohde & Schwarz");
        assertThat(jobs.get(1).link()).isEqualTo("https://www.glassdoor.co.in/job-listing/j?jl=1010347205739");
    }

    @Test
    void readsLinkedInAndNaukri() {
        List<AlertJob> linkedIn = AlertMailParser.parse(AlertPlatform.LINKEDIN, LINKEDIN, null, RECEIVED);
        assertThat(linkedIn).extracting(AlertJob::id).containsExactly("linkedin-4123456789", "linkedin-4123456790");
        assertThat(linkedIn.get(0).companyName()).isEqualTo("Acme Software");
        assertThat(linkedIn.get(0).location()).isEqualTo("Noida, Uttar Pradesh, India");
        assertThat(linkedIn.get(0).link()).isEqualTo("https://www.linkedin.com/jobs/view/4123456789");

        List<AlertJob> naukri = AlertMailParser.parse(AlertPlatform.NAUKRI, NAUKRI, null, RECEIVED);
        assertThat(naukri).hasSize(1);
        assertThat(naukri.get(0).id()).isEqualTo("naukri-241224500123");
        assertThat(naukri.get(0).companyName()).isEqualTo("Infotech Solutions");
        assertThat(naukri.get(0).experience()).isEqualTo("0-1 Yrs");
        assertThat(naukri.get(0).location()).isEqualTo("Noida");
        assertThat(naukri.get(0).salary()).isEqualTo("3-4 Lacs PA");
    }

    @Test
    void findsThePlatformFromTheSender() {
        assertThat(AlertPlatform.fromSender("info@jobfeed.hirist.com")).isEqualTo(AlertPlatform.HIRIST);
        assertThat(AlertPlatform.fromSender("donotreply@jobalert.indeed.com")).isEqualTo(AlertPlatform.INDEED);
        assertThat(AlertPlatform.fromSender("noreply@glassdoor.com")).isEqualTo(AlertPlatform.GLASSDOOR);
        assertThat(AlertPlatform.fromSender("jobalerts-noreply@linkedin.com")).isEqualTo(AlertPlatform.LINKEDIN);
        assertThat(AlertPlatform.fromSender("jobalert@naukri.com")).isEqualTo(AlertPlatform.NAUKRI);
        assertThat(AlertPlatform.fromSender("friend@gmail.com")).isNull();
    }

    @Test
    void readsTheHiristPage() {
        String page = "<h1>Full Stack Engineer - Java/Spring Boot</h1><div>IntraEdge</div><div>Posted on: 22/12/2026</div>"
                + "<h2>Job Description</h2><p>Experience : 3+ years</p><ul><li>Java, Spring Boot, React</li></ul>"
                + "<h3>Similar jobs that you might be interested in</h3><p>Other job</p>";
        JobPageReader.Details d = HiristPageReader.details(page).orElseThrow();
        assertThat(d.description()).contains("Java, Spring Boot, React").doesNotContain("Similar jobs").doesNotContain("Other job");
        assertThat(d.postedAt()).isEqualTo(Instant.parse("2026-12-21T18:30:00Z"));
    }

    // ── building the job ────────────────────────────────────────────────────

    @Test
    void buildsAJobWithFitJavaJobAndEmailsFromTheSameRules() {
        AlertJob alert = AlertMailParser.parse(AlertPlatform.INDEED, INDEED_HTML, INDEED_TEXT, RECEIVED).get(1);
        Job job = JobAlertService.toJob(alert, null, RECEIVED, NOW);

        assertThat(job.getPlatform()).isEqualTo(Job.PLATFORM_EMAIL_ALERT);
        assertThat(job.getSource()).isEqualTo("Indeed");
        assertThat(job.getCountry()).isEqualTo("IN");
        assertThat(job.getFit()).isEqualTo(JobFit.MATCH); // "Fresher" in the title
        assertThat(job.getEmails()).containsExactly("hr@tekfriday.com");
        assertThat(job.getStatus()).isEqualTo(JobStatus.NEW);
        assertThat(job.getSavedAt()).isEqualTo(NOW);
        assertThat(job.getDedupeKey()).isEqualTo("tekfriday|sql server developer (fresher)|hyderabad");

        AlertJob hirist = AlertMailParser.parse(AlertPlatform.HIRIST, HIRIST, null, RECEIVED).get(1);
        Job intraEdge = JobAlertService.toJob(hirist, new JobPageReader.Details("Java, Spring Boot, React", null), RECEIVED, NOW);
        assertThat(intraEdge.getMinExperience()).isEqualTo(3);
        assertThat(intraEdge.getFit()).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(intraEdge.getJavaJob()).isTrue();
        assertThat(intraEdge.getPostedAt()).isEqualTo(RECEIVED);

        Job remote = JobAlertService.toJob(AlertMailParser.parse(AlertPlatform.HIRIST, HIRIST, null, RECEIVED).get(2), null, RECEIVED, NOW);
        assertThat(remote.getRemote()).isTrue();
    }

    // ── the run ─────────────────────────────────────────────────────────────

    @Test
    void savesNewIndiaJobsOnceAndSkipsAbroadAndRepeats() {
        JobSearchTest.FakeStore store = new JobSearchTest.FakeStore();
        FakeMailbox mailbox = new FakeMailbox();
        mailbox.mails.add(new AlertMailbox.AlertMail("info@jobfeed.hirist.com", "IT/Tech Jobs", RECEIVED, HIRIST, null));
        mailbox.mails.add(new AlertMailbox.AlertMail("donotreply@jobalert.indeed.com", "Java", RECEIVED, INDEED_HTML, INDEED_TEXT));
        mailbox.mails.add(new AlertMailbox.AlertMail("jobalerts-noreply@linkedin.com", "Jobs", RECEIVED, LINKEDIN, null));
        mailbox.mails.add(new AlertMailbox.AlertMail("friend@gmail.com", "hi", RECEIVED, "<p>hello</p>", null));
        FakePages pages = new FakePages();
        JobAlertService service = service(mailbox, pages, store);

        JobAlertService.Report first = service.run();

        assertThat(first.error()).isNull();
        assertThat(first.found()).isEqualTo(7);
        assertThat(first.saved()).isEqualTo(6);
        assertThat(first.notIndia()).isEqualTo(1); // Austin, TX
        assertThat(first.pagesRead()).isEqualTo(2); // pages-per-run is 2 in this test
        assertThat(pages.opened).containsExactly("https://www.hirist.tech/j/full-stack-developer-javascript-0-1-yrs-1686083",
                "https://www.hirist.tech/j/full-stack-engineer-javaspring-boot-1685819");
        assertThat(first.byPlatform()).containsKeys("Hirist", "Indeed", "LinkedIn");
        assertThat(mailbox.askedSenders).contains("hirist", "indeed.com", "glassdoor", "linkedin.com", "naukri.com");
        assertThat(store.jobs.get("linkedin-4123456789").getJavaJob()).isTrue();

        store.jobs.get("indeed-6c3fa2522756e1ff").setStatus(JobStatus.APPLIED);
        JobAlertService.Report second = service.run();
        assertThat(second.saved()).isZero();
        assertThat(second.already()).isEqualTo(6);
        assertThat(store.jobs.get("indeed-6c3fa2522756e1ff").getStatus()).isEqualTo(JobStatus.APPLIED); // never overwritten
    }

    @Test
    void companyAlertsFromTheConfiguredSendersAreSaved() {
        JobSearchTest.FakeStore store = new JobSearchTest.FakeStore();
        FakeMailbox mailbox = new FakeMailbox();
        mailbox.mails.add(new AlertMailbox.AlertMail("noreply@honeywell.com", "New job opportunities at Honeywell", RECEIVED, HONEYWELL, null));

        JobAlertService.Report report = service(mailbox, new FakePages(), store).run();

        assertThat(mailbox.askedSenders).contains("honeywell.com");
        assertThat(report.saved()).isEqualTo(4);
        assertThat(report.byPlatform()).containsKey("Honeywell");
        assertThat(store.jobs.values()).allSatisfy(j -> assertThat(j.getSource()).isEqualTo("Honeywell"));
    }

    @Test
    void sameJobFromAnotherSourceWithin30DaysIsSkipped() {
        JobSearchTest.FakeStore store = new JobSearchTest.FakeStore();
        Job fromSearch = new Job();
        fromSearch.setId("jsearch-1");
        fromSearch.setDedupeKey("tekfriday|sql server developer (fresher)|hyderabad");
        fromSearch.setSavedAt(NOW.minus(Duration.ofDays(3)));
        store.insertIfAbsent(fromSearch);
        FakeMailbox mailbox = new FakeMailbox();
        mailbox.mails.add(new AlertMailbox.AlertMail("donotreply@jobalert.indeed.com", "Java", RECEIVED, INDEED_HTML, INDEED_TEXT));

        JobAlertService.Report report = service(mailbox, new FakePages(), store).run();

        assertThat(report.saved()).isEqualTo(1);
        assertThat(store.jobs).doesNotContainKey("indeed-ae269c201ebd8aea");
    }

    @Test
    void sameSiteWithAnotherJobIdIsADifferentOpening() {
        String accenture = """
                <a href="https://www.linkedin.com/comm/jobs/view/4505506988/?t=1"><td>Custom Software Engineer</td><td>Accenture &middot; Gurugram</td></a>
                <a href="https://www.linkedin.com/comm/jobs/view/4505522262/?t=2"><td>Custom Software Engineer</td><td>Accenture &middot; Gurugram</td></a>
                <a href="https://www.linkedin.com/comm/jobs/view/4505517452/?t=3"><td>Custom Software Engineer</td><td>Accenture &middot; Gurugram</td></a>
                <a href="https://www.linkedin.com/comm/jobs/alerts">Manage alerts</a>
                """;
        JobSearchTest.FakeStore store = new JobSearchTest.FakeStore();
        Job fromSearch = new Job(); // the job search already saved one of them under its bare LinkedIn id
        fromSearch.setId("4505517452");
        fromSearch.setSource("LinkedIn");
        fromSearch.setDedupeKey("accenture|custom software engineer|gurugram");
        fromSearch.setSavedAt(NOW.minus(Duration.ofDays(1)));
        store.insertIfAbsent(fromSearch);
        FakeMailbox mailbox = new FakeMailbox();
        mailbox.mails.add(new AlertMailbox.AlertMail("jobalerts-noreply@linkedin.com", "Jobs", RECEIVED, accenture, null));

        JobAlertService.Report report = service(mailbox, new FakePages(), store).run();

        assertThat(report.saved()).isEqualTo(2);
        assertThat(report.already()).isEqualTo(1);
        assertThat(store.jobs).containsKeys("linkedin-4505506988", "linkedin-4505522262").doesNotContainKey("linkedin-4505517452");
    }

    @Test
    void reportsWhenGmailIsNotSetUpOrFails() {
        FakeMailbox mailbox = new FakeMailbox();
        mailbox.configured = false;
        assertThat(service(mailbox, new FakePages(), new JobSearchTest.FakeStore()).run().error()).contains("Gmail is not set up");

        FakeMailbox broken = new FakeMailbox();
        broken.fail = true;
        assertThat(service(broken, new FakePages(), new JobSearchTest.FakeStore()).run().error()).isEqualTo("Could not read Gmail");
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static JobAlertService service(AlertMailbox mailbox, JobPageReader pages, JobStore store) {
        JobAlertProperties props = new JobAlertProperties(true, null, null, null, 2, null, Duration.ZERO,
                List.of(new JobAlertProperties.CompanySender("honeywell.com", "Honeywell")));
        return new JobAlertService(mailbox, pages, store, props, Clock.fixed(NOW, ZoneOffset.UTC), ms -> { });
    }

    static class FakeMailbox implements AlertMailbox {
        boolean configured = true;
        boolean fail;
        final List<AlertMail> mails = new ArrayList<>();
        List<String> askedSenders = List.of();

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public List<AlertMail> alertsSince(Instant since, List<String> senders) {
            if (fail) throw new IllegalStateException("IMAP down");
            assertThat(since).isEqualTo(NOW.minus(Duration.ofHours(26)));
            askedSenders = senders;
            return mails;
        }
    }

    static class FakePages implements JobPageReader {
        final List<String> opened = new ArrayList<>();

        @Override
        public Optional<Details> read(String url) {
            opened.add(url);
            return Optional.of(new Details("Full description from the page.", null));
        }
    }
}
