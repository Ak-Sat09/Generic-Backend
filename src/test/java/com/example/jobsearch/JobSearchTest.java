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
        try (InputStream in = JobSearchTest.class.getResourceAsStream("/jsearch-sample.json")) {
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

    // ── helpers ─────────────────────────────────────────────────────────────

    private static JsonNode sampleUnchecked() {
        try {
            return sample();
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
        public boolean insertIfAbsent(Job job) {
            return jobs.putIfAbsent(job.getId(), job) == null;
        }

        @Override
        public Page find(Filter filter, int page, int size) {
            return new Page(new ArrayList<>(jobs.values()), jobs.size());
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
