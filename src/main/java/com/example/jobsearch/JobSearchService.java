package com.example.jobsearch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs searches: count the request first, call JSearch once (no retries), save only new jobs.
 * In a batch, one failed search is logged and the next one still runs.
 */
@Service
public class JobSearchService {

    private static final Logger log = LoggerFactory.getLogger(JobSearchService.class);

    private final JobSource source;
    private final JobStore store;
    private final RequestLimiter limiter;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    JobSearchService(JobSource source, JobStore store, RequestLimiter limiter) {
        this(source, store, limiter, Clock.systemUTC());
    }

    JobSearchService(JobSource source, JobStore store, RequestLimiter limiter, Clock clock) {
        this.source = source;
        this.store = store;
        this.limiter = limiter;
        this.clock = clock;
    }

    /** One search. Throws JobSearchException when the limit is reached or the call fails. */
    public Result runOne(JobSearchProperties.Search search) {
        if (search == null || !StringUtils.hasText(search.query())) {
            throw new JobSearchException(HttpStatus.BAD_REQUEST, "Give a search query");
        }
        if (!source.configured()) {
            throw new JobSearchException(HttpStatus.SERVICE_UNAVAILABLE, "Job search is not set up (OPENWEBNINJA_API_KEY)");
        }
        limiter.reserve(); // counted even if the call below fails
        List<Job> jobs = JobParser.jobs(source.search(search), clock.instant());
        int saved = 0;
        for (Job job : jobs) {
            if (store.insertIfAbsent(job)) saved++;
        }
        Result result = new Result(search.query(), jobs.size(), saved, jobs.size() - saved, null);
        log.info("Job search '{}': found {}, new {}, already saved {}", result.query(), result.found(), result.saved(), result.skipped());
        return result;
    }

    /** Every search of a batch, in order; failures are logged and skipped. */
    public List<Result> runBatch(JobSearchProperties.Batch batch) {
        List<Result> results = new ArrayList<>();
        for (JobSearchProperties.Search search : batch.searches()) {
            try {
                results.add(runOne(search));
            } catch (JobSearchException e) {
                log.warn("Job search '{}' failed: {}", search.query(), e.getMessage());
                results.add(new Result(search.query(), 0, 0, 0, e.getMessage()));
            } catch (RuntimeException e) {
                log.error("Job search '{}' failed unexpectedly: {}", search.query(), e.toString());
                results.add(new Result(search.query(), 0, 0, 0, "Unexpected error"));
            }
        }
        int saved = results.stream().mapToInt(Result::saved).sum();
        long failed = results.stream().filter(r -> r.error() != null).count();
        log.info("Job search batch '{}' done: {} searches, {} new jobs, {} failed", batch.name(), results.size(), saved, failed);
        return results;
    }

    /** @param error null when the search worked */
    public record Result(String query, int found, int saved, int skipped, String error) {
    }
}
