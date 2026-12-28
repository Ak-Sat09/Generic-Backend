package com.example.jobsearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Never calls the real API: all jobs come from src/test/resources/jsearch-sample.json. */
class JobSearchTest {

    private static final Instant NOW = Instant.parse("2026-12-23T22:30:00Z"); // 4 AM India time on the 24th

    private static JsonNode sample() throws IOException {
        return sample("/jsearch-sample.json");
    }

    private static JsonNode sample(String file) throws IOException {
        try (InputStream in = JobSearchTest.class.getResourceAsStream(file)) {
            return new ObjectMapper().readTree(in);
        }
    }

    private static JobSearchProperties props(int daily, int monthly) {
        return new JobSearchProperties(true, "test-key", null, null, null, "admin", "Asia/Kolkata", daily, monthly, null, List.of());
    }

    // ── experience ──────────────────────────────────────────────────────────

    @Test
    void readsExperience() {
        assertThat(ExperienceParser.parse("Java Developer", "0-1 year experience")).isEqualTo(new ExperienceParser.Experience(0, 1));
        assertThat(ExperienceParser.parse(null, "Need 1 to 3 years in Java")).isEqualTo(new ExperienceParser.Experience(1, 3));
        assertThat(ExperienceParser.parse(null, "3+ years of Java")).isEqualTo(new ExperienceParser.Experience(3, null));
        assertThat(ExperienceParser.parse("Java Fresher", "Join us")).isEqualTo(new ExperienceParser.Experience(0, 0));
        assertThat(ExperienceParser.parse(null, "Minimum 2 years in backend")).isEqualTo(new ExperienceParser.Experience(2, null));
        assertThat(ExperienceParser.parse(null, "2 years of experience with Spring")).isEqualTo(new ExperienceParser.Experience(2, null));
        assertThat(ExperienceParser.parse("Java Developer", "Great team, good pay")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
        assertThat(ExperienceParser.parse(null, null)).isEqualTo(ExperienceParser.Experience.UNKNOWN);
    }

    @Test
    void salaryRangesAreNotExperience() {
        assertThat(ExperienceParser.parse(null, "Salary 3-5 LPA, 50K-93.5K a year")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
        assertThat(ExperienceParser.parse(null, "1.5 years preferred")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
    }

    // ── emails ──────────────────────────────────────────────────────────────

    @Test
    void findsEmails() {
        assertThat(EmailExtractor.find("Mail HR@Acme.in or hr@acme.in, also jobs.team+india@acme.co.uk. Icon: logo@2x.png, test@example.com"))
                .containsExactly("hr@acme.in", "jobs.team+india@acme.co.uk");
        assertThat(EmailExtractor.find("No contact here")).isEmpty();
        assertThat(EmailExtractor.find((String) null)).isEmpty();
    }

    // ── parsing the sample, null fields ─────────────────────────────────────

    @Test
    void parsesSampleIncludingNullFields() throws IOException {
        List<Job> jobs = JobParser.jobs(sample(), NOW);

        assertThat(jobs).extracting(Job::getId).containsExactly("uid-001", "id-002", "uid-003");

        Job first = jobs.get(0);
        assertThat(first.getTitle()).isEqualTo("Java Developer");
        assertThat(first.getCompanyName()).isEqualTo("Acme Tech");
        assertThat(first.getLocation()).isEqualTo("Noida, Uttar Pradesh");
        assertThat(first.getJobType()).isEqualTo("Full-time");
        assertThat(first.getRemote()).isFalse();
        assertThat(first.getApplyLink()).isEqualTo("https://acmetech.in/jobs/1");
        assertThat(first.getSource()).isEqualTo("LinkedIn");
        assertThat(first.getPlatform()).isEqualTo("JSEARCH");
        assertThat(first.getPostedAt()).isEqualTo(Instant.parse("2026-12-23T00:00:00Z"));
        assertThat(first.getMinExperience()).isZero();
        assertThat(first.getMaxExperience()).isEqualTo(1);
        assertThat(first.getEmails()).containsExactly("hr@acmetech.in", "careers@acmetech.in");
        assertThat(first.getStatus()).isEqualTo(JobStatus.NEW);
        assertThat(first.getSavedAt()).isEqualTo(NOW);

        Job empty = jobs.get(1); // every field null, job_id used as id
        assertThat(empty.getTitle()).isNull();
        assertThat(empty.getCompanyName()).isNull();
        assertThat(empty.getRemote()).isNull();
        assertThat(empty.getPostedAt()).isNull();
        assertThat(empty.getMinExperience()).isNull();
        assertThat(empty.getMaxExperience()).isNull();
        assertThat(empty.getEmails()).isEmpty();
        assertThat(empty.getStatus()).isEqualTo(JobStatus.NEW);

        assertThat(jobs.get(2).getMinExperience()).isEqualTo(3);
        assertThat(jobs.get(2).getMaxExperience()).isNull();
        assertThat(jobs.get(2).getRemote()).isTrue();
    }

    @Test
    void missingOrBrokenResponsesGiveNoJobs() throws IOException {
        assertThat(JobParser.jobs(null, NOW)).isEmpty();
        assertThat(JobParser.jobs(new ObjectMapper().readTree("{\"data\":null}"), NOW)).isEmpty();
        assertThat(JobParser.jobs(new ObjectMapper().readTree("{\"status\":\"OK\"}"), NOW)).isEmpty();
    }

    // ── duplicates ──────────────────────────────────────────────────────────

    @Test
    void savedJobsAreSkippedAndTheirStatusStays() throws IOException {
        FakeStore store = new FakeStore();
        JobSearchService service = service(store, new FakeUsage(), props(7, 190), search -> sampleUnchecked());

        JobSearchService.Result first = service.runOne(new JobSearchProperties.Search("java developer in noida", false));
        assertThat(first.found()).isEqualTo(3);
        assertThat(first.saved()).isEqualTo(3);

        store.setStatus("uid-001", JobStatus.APPLIED, NOW);
        JobSearchService.Result second = service.runOne(new JobSearchProperties.Search("java developer in noida", false));

        assertThat(second.saved()).isZero();
        assertThat(second.skipped()).isEqualTo(3);
        assertThat(store.jobs.get("uid-001").getStatus()).isEqualTo(JobStatus.APPLIED);
    }

    // ── request limit ───────────────────────────────────────────────────────

    @Test
    void stopsAtTheDailyLimitAndCountsFailedCalls() {
        FakeUsage usage = new FakeUsage();
        List<String> called = new ArrayList<>();
        JobSearchService service = service(new FakeStore(), usage, props(3, 190), search -> {
            called.add(search.query());
            if (search.query().equals("b")) throw new JobSearchException(org.springframework.http.HttpStatus.BAD_GATEWAY, "JSearch answered 500");
            return sampleUnchecked();
        });
        JobSearchProperties.Batch batch = new JobSearchProperties.Batch("test", "0 0 4 * * *", List.of(
                new JobSearchProperties.Search("a", false), new JobSearchProperties.Search("b", false),
                new JobSearchProperties.Search("c", false), new JobSearchProperties.Search("d", false)));

        List<JobSearchService.Result> results = service.runBatch(batch);

        assertThat(called).containsExactly("a", "b", "c"); // "b" failed but was counted, "d" was over the limit
        assertThat(results).extracting(JobSearchService.Result::error)
                .containsExactly(null, "JSearch answered 500", null, results.get(3).error());
        assertThat(results.get(3).error()).contains("daily limit of 3");
        assertThat(usage.total).isEqualTo(3);
    }

    @Test
    void stopsAtTheMonthlyLimitAndARestartKeepsTheCount() {
        FakeUsage usage = new FakeUsage(); // stands in for the database, which survives restarts
        usage.total = 190;
        JobSearchService service = service(new FakeStore(), usage, props(7, 190), search -> sampleUnchecked());

        assertThatThrownBy(() -> service.runOne(new JobSearchProperties.Search("java developer in noida", false)))
                .isInstanceOf(JobSearchException.class).hasMessageContaining("monthly limit of 190");

        JobSearchService afterRestart = service(new FakeStore(), usage, props(7, 190), search -> sampleUnchecked());
        assertThatThrownBy(() -> afterRestart.runOne(new JobSearchProperties.Search("x", false))).isInstanceOf(JobSearchException.class);
    }

    @Test
    void usesIndiaDateForTheDailyCount() {
        FakeUsage usage = new FakeUsage();
        new RequestLimiter(usage, props(7, 190), Clock.fixed(NOW, ZoneOffset.UTC)).reserve();
        assertThat(usage.days).containsKey("2026-12/24"); // 22:30 UTC on the 23rd is 4 AM on the 24th in India
    }

    @Test
    void emptyQueryIsRefusedWithoutUsingARequest() {
        FakeUsage usage = new FakeUsage();
        JobSearchService service = service(new FakeStore(), usage, props(7, 190), search -> sampleUnchecked());
        assertThatThrownBy(() -> service.runOne(new JobSearchProperties.Search(" ", false))).isInstanceOf(JobSearchException.class);
        assertThat(usage.total).isZero();
    }

    @Test
    void noKeyMeansNoRequestIsCounted() {
        FakeUsage usage = new FakeUsage();
        JobSource notSetUp = new JobSource() {
            @Override
            public JsonNode search(JobSearchProperties.Search search) {
                throw new AssertionError("must not be called");
            }

            @Override
            public boolean configured() {
                return false;
            }
        };
        JobSearchService service = service(new FakeStore(), usage, props(7, 190), notSetUp);

        assertThatThrownBy(() -> service.runOne(new JobSearchProperties.Search("java", false)))
                .isInstanceOf(JobSearchException.class).hasMessageContaining("not set up");
        assertThat(usage.total).isZero();
    }

    // ── India only (point 2) ────────────────────────────────────────────────

    @Test
    void keepsOnlyIndiaJobs() throws IOException {
        FakeStore store = new FakeStore();
        JobSearchService service = service(store, new FakeUsage(), props(7, 190), search -> sampleUnchecked("/jsearch-sample-india.json"));

        JobSearchService.Result r = service.runOne(new JobSearchProperties.Search("java fresher in Noida, India", false));

        assertThat(r.notIndia()).isEqualTo(2); // US by job_country, Dubai by location text
        assertThat(store.jobs).containsKeys("in-1", "unknown-1", "in-3").doesNotContainKeys("us-1", "ae-1");
        assertThat(IndiaFilter.isIndia(null, "Noida, Uttar Pradesh")).isTrue();
        assertThat(IndiaFilter.isIndia(null, "Chicago, IL")).isFalse();
        assertThat(IndiaFilter.isIndia(null, "Chennai, TN")).isTrue();
        assertThat(IndiaFilter.isIndia(null, "Anywhere")).isTrue();
        assertThat(IndiaFilter.isIndia(null, null)).isTrue();
        assertThat(IndiaFilter.isIndia("in", "London")).isTrue();
        assertThat(IndiaFilter.isIndia("GB", "Bengaluru")).isFalse();
    }

    // ── experience (point 3) ────────────────────────────────────────────────

    @Test
    void readsMoreExperienceWordsAndIgnoresCompanyAge() {
        assertThat(ExperienceParser.parse(null, "more than 3 years in Java")).isEqualTo(new ExperienceParser.Experience(3, null));
        assertThat(ExperienceParser.parse(null, "at least 3 years with Spring")).isEqualTo(new ExperienceParser.Experience(3, null));
        assertThat(ExperienceParser.parse(null, "minimum 3 years")).isEqualTo(new ExperienceParser.Experience(3, null));
        assertThat(ExperienceParser.parse(null, "57 years of profitability. Freshers welcome.")).isEqualTo(new ExperienceParser.Experience(0, 0));
        assertThat(ExperienceParser.parse(null, "For over 25 years we have served clients.")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
        assertThat(ExperienceParser.parse(null, "25+ years of excellence. Need 0-1 year Java.")).isEqualTo(new ExperienceParser.Experience(0, 1));
        assertThat(ExperienceParser.parse(null, "Founded 30 years ago")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
        assertThat(ExperienceParser.parse(null, "40+ years in the market")).isEqualTo(ExperienceParser.Experience.UNKNOWN);
    }

    // ── fit (point 4) ───────────────────────────────────────────────────────

    @Test
    void worksOutFitInOrder() {
        assertThat(FitClassifier.fit(2, "Java Fresher")).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(FitClassifier.fit(0, "Sr. Java Developer")).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(FitClassifier.fit(null, "Team Lead - Java")).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(FitClassifier.fit(null, "Solution Architect")).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(FitClassifier.fit(1, "Java Developer")).isEqualTo(JobFit.MATCH);
        assertThat(FitClassifier.fit(null, "Java Intern")).isEqualTo(JobFit.MATCH);
        assertThat(FitClassifier.fit(null, "Graduate Engineer Trainee")).isEqualTo(JobFit.MATCH);
        assertThat(FitClassifier.fit(null, "International Sales Java Developer")).isEqualTo(JobFit.CHECK);
        assertThat(FitClassifier.fit(null, "Leading Java Developer")).isEqualTo(JobFit.CHECK);
        assertThat(FitClassifier.fit(null, null)).isEqualTo(JobFit.CHECK);
        assertThat(JobFit.MATCH.rank()).isLessThan(JobFit.CHECK.rank());
        assertThat(JobFit.CHECK.rank()).isLessThan(JobFit.TOO_SENIOR.rank());
    }

    // ── javaJob (point 5) ───────────────────────────────────────────────────

    @Test
    void javaJobNeedsTheWordJava() {
        assertThat(FitClassifier.javaJob("Java Developer", null)).isTrue();
        assertThat(FitClassifier.javaJob("Backend Engineer", "Spring Boot, JAVA 17")).isTrue();
        assertThat(FitClassifier.javaJob("Java/J2EE Developer", null)).isTrue();
        assertThat(FitClassifier.javaJob("JavaScript Developer", "React and JavaScript")).isFalse();
        assertThat(FitClassifier.javaJob(null, null)).isFalse();
    }

    // ── emails (point 6) ────────────────────────────────────────────────────

    @Test
    void skipsEmailsThatAreNotHiringContacts() {
        assertThat(EmailExtractor.find("hr@acme.in, accommodation@acme.in, privacy@acme.in, noreply@acme.in, "
                + "no-reply@acme.in, support@acme.in, abuse@acme.in, careers@acme.in"))
                .containsExactly("hr@acme.in", "careers@acme.in");
    }

    // ── duplicates (point 7) ────────────────────────────────────────────────

    @Test
    void sameCompanyTitleCityWithinThirtyDaysIsSkipped() throws IOException {
        FakeStore store = new FakeStore();
        JobSearchService service = service(store, new FakeUsage(), props(7, 190), search -> sampleUnchecked("/jsearch-sample-india.json"));

        service.runOne(new JobSearchProperties.Search("java fresher", false));

        // "in-2" is "acme tech" + "JAVA  fresher " + "Noida" on another site: same as "in-1" once capitals and spaces are ignored
        assertThat(store.jobs).containsKey("in-1").doesNotContainKey("in-2");
        assertThat(JobParser.dedupeKey(" Acme  Tech ", "Java Fresher", "Noida, Uttar Pradesh")).isEqualTo("acme tech|java fresher|noida");
        assertThat(JobParser.dedupeKey(null, "Java", "Noida")).isNull();
    }

    @Test
    void sameSiteWithAnotherJobIdIsSaved() throws IOException {
        FakeStore store = new FakeStore();
        Job other = new Job(); // another opening from the same site (no publisher, like "in-1")
        other.setId("other-1");
        other.setDedupeKey("acme tech|java fresher|noida");
        other.setSavedAt(NOW.minus(java.time.Duration.ofDays(2)));
        store.jobs.put("other-1", other);

        service(store, new FakeUsage(), props(7, 190), search -> sampleUnchecked("/jsearch-sample-india.json"))
                .runOne(new JobSearchProperties.Search("java fresher", false));

        assertThat(store.jobs).containsKeys("other-1", "in-1");
    }

    @Test
    void sameJobOlderThanThirtyDaysIsSavedAgain() throws IOException {
        FakeStore store = new FakeStore();
        Job old = new Job();
        old.setId("old-1");
        old.setDedupeKey("acme tech|java fresher|noida");
        old.setSavedAt(NOW.minus(java.time.Duration.ofDays(31)));
        store.jobs.put("old-1", old);

        service(store, new FakeUsage(), props(7, 190), search -> sampleUnchecked("/jsearch-sample-india.json"))
                .runOne(new JobSearchProperties.Search("java fresher", false));

        assertThat(store.jobs).containsKey("in-1");
    }

    // ── remote unknown (point 8) ────────────────────────────────────────────

    @Test
    void missingRemoteStaysUnknown() throws IOException {
        List<Job> jobs = JobParser.jobs(sample("/jsearch-sample-india.json"), NOW);
        Job noRemoteField = jobs.stream().filter(j -> j.getId().equals("unknown-1")).findFirst().orElseThrow();
        assertThat(noRemoteField.getRemote()).isNull();
        assertThat(jobs.get(0).getRemote()).isFalse();
    }

    // ── job list (point 9) ──────────────────────────────────────────────────

    @Test
    void listHidesTooSeniorUnlessAsked() {
        assertThat(JobController.fits(null, false)).containsExactlyInAnyOrder(JobFit.MATCH, JobFit.CHECK);
        assertThat(JobController.fits(null, true)).containsExactlyInAnyOrder(JobFit.MATCH, JobFit.CHECK, JobFit.TOO_SENIOR);
        assertThat(JobController.fits(JobFit.TOO_SENIOR, false)).containsExactly(JobFit.TOO_SENIOR);

        FakeStore store = new FakeStore();
        JobSearchProperties props = props(7, 190);
        JobController controller = new JobController(store, service(store, new FakeUsage(), props, s -> null),
                new RequestLimiter(new FakeUsage(), props), props, Clock.fixed(NOW, ZoneOffset.UTC));
        controller.list("admin", null, null, true, false, null, 1, null, 0, 20);
        assertThat(store.lastFilter.fits()).doesNotContain(JobFit.TOO_SENIOR);
        assertThat(store.lastFilter.javaJob()).isTrue();
        assertThat(store.lastFilter.maxExperience()).isEqualTo(1);
    }

    @Test
    void savedJobsGetFitJavaAndRankFromTheirText() throws IOException {
        List<Job> jobs = JobParser.jobs(sample("/jsearch-sample-india.json"), NOW);
        Job fresher = jobs.get(0);
        Job senior = jobs.stream().filter(j -> j.getId().equals("in-3")).findFirst().orElseThrow();

        assertThat(fresher.getFit()).isEqualTo(JobFit.MATCH);
        assertThat(fresher.getFitRank()).isZero();
        assertThat(fresher.getJavaJob()).isTrue();
        assertThat(fresher.getEmails()).containsExactly("careers@acme.in");
        assertThat(fresher.getCountry()).isEqualTo("IN");
        assertThat(senior.getFit()).isEqualTo(JobFit.TOO_SENIOR);
        assertThat(senior.getMinExperience()).isNull(); // "57 years of profitability" is not experience
    }

    // ── old data (point 10) ─────────────────────────────────────────────────

    @Test
    void recomputeUpdatesTextFieldsButNeverStatus() {
        FakeStore store = new FakeStore();
        Job saved = new Job();
        saved.setId("old");
        saved.setTitle("Java Intern");
        saved.setDescription("0-1 year. Mail hr@acme.in or support@acme.in");
        saved.setLocation("Noida");
        saved.setCompanyName("Acme");
        saved.setStatus(JobStatus.APPLIED);
        saved.setSavedAt(NOW);
        store.jobs.put("old", saved);
        Job abroad = new Job();
        abroad.setId("abroad");
        abroad.setLocation("Chicago, IL");
        abroad.setStatus(JobStatus.NEW);
        store.jobs.put("abroad", abroad);
        JobSearchService service = service(store, new FakeUsage(), props(7, 190), s -> null);

        assertThat(service.recomputeSaved()).isEqualTo(2);
        Job after = store.jobs.get("old");
        assertThat(after.getStatus()).isEqualTo(JobStatus.APPLIED);
        assertThat(after.getMinExperience()).isZero();
        assertThat(after.getMaxExperience()).isEqualTo(1);
        assertThat(after.getEmails()).containsExactly("hr@acme.in");
        assertThat(after.getFit()).isEqualTo(JobFit.MATCH);
        assertThat(after.getJavaJob()).isTrue();

        assertThat(service.savedNotInIndia()).extracting(Job::getId).containsExactly("abroad");
        assertThat(service.deleteSavedNotInIndia()).isEqualTo(1);
        assertThat(store.jobs).containsOnlyKeys("old");
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static JsonNode sampleUnchecked() {
        return sampleUnchecked("/jsearch-sample.json");
    }

    private static JsonNode sampleUnchecked(String file) {
        try {
            return sample(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JobSearchService service(JobStore store, UsageStore usage, JobSearchProperties props, JobSource source) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        return new JobSearchService(source, store, new RequestLimiter(usage, props, clock), clock);
    }

    /** Insert-only, like the Mongo store. */
    static class FakeStore implements JobStore {
        final Map<String, Job> jobs = new LinkedHashMap<>();

        @Override
        public boolean exists(String id) {
            return jobs.containsKey(id);
        }

        @Override
        public boolean insertIfAbsent(Job job) {
            return jobs.putIfAbsent(job.getId(), job) == null;
        }

        @Override
        public boolean existsSimilarFromOtherSourceSince(String dedupeKey, String source, Instant since) {
            return jobs.values().stream().anyMatch(j -> dedupeKey.equals(j.getDedupeKey()) && !j.getSavedAt().isBefore(since)
                    && !java.util.Objects.equals(source, j.getSource()));
        }

        @Override
        public Page find(Filter filter, int page, int size) {
            lastFilter = filter;
            return new Page(new ArrayList<>(jobs.values()), jobs.size());
        }

        Filter lastFilter;

        @Override
        public List<Job> all() {
            return new ArrayList<>(jobs.values());
        }

        @Override
        public void updateDerived(Job job) {
            jobs.put(job.getId(), job);
        }

        @Override
        public List<Job> coldEmailCandidates(Instant since) {
            return jobs.values().stream().filter(j -> !j.getSavedAt().isBefore(since) && !j.getEmails().isEmpty()
                    && Boolean.TRUE.equals(j.getJavaJob()) && j.getColdEmailedAt() == null).toList();
        }

        @Override
        public void markColdEmailed(String id, List<String> to, Instant at) {
            Job j = jobs.get(id);
            j.setColdEmailedAt(at);
            j.setColdEmailedTo(to);
        }

        @Override
        public long deleteByIds(List<String> ids) {
            long n = 0;
            for (String id : ids) if (jobs.remove(id) != null) n++;
            return n;
        }

        @Override
        public Optional<Job> setStatus(String id, JobStatus status, Instant now) {
            Job job = jobs.get(id);
            if (job != null) job.setStatus(status);
            return Optional.ofNullable(job);
        }
    }

    /** Same rules as the Mongo counter. */
    static class FakeUsage implements UsageStore {
        long total;
        final Map<String, Long> days = new HashMap<>();

        @Override
        public boolean tryCount(String month, String day, int dailyLimit, int monthlyLimit) {
            String key = month + "/" + day;
            if (total >= monthlyLimit || days.getOrDefault(key, 0L) >= dailyLimit) return false;
            total++;
            days.merge(key, 1L, Long::sum);
            return true;
        }

        @Override
        public long[] used(String month, String day) {
            return new long[]{days.getOrDefault(month + "/" + day, 0L), total};
        }
    }
}
