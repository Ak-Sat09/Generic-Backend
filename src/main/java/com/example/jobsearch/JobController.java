package com.example.jobsearch;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Saved jobs. Same protection as the contacts page: the X-Admin-Key header
 * (JOBSEARCH_ADMIN_KEY, or EMAIL_OUTREACH_ADMIN_KEY when that is not set).
 */
@RestController
@RequestMapping("/api/jobs")
class JobController {

    static final int MAX_PAGE_SIZE = 100;

    private final JobStore store;
    private final JobSearchService service;
    private final RequestLimiter limiter;
    private final byte[] adminKey;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    JobController(JobStore store, JobSearchService service, RequestLimiter limiter, JobSearchProperties properties) {
        this(store, service, limiter, properties, Clock.systemUTC());
    }

    JobController(JobStore store, JobSearchService service, RequestLimiter limiter, JobSearchProperties properties, Clock clock) {
        this.store = store;
        this.service = service;
        this.limiter = limiter;
        this.adminKey = StringUtils.hasText(properties.adminKey()) ? properties.adminKey().getBytes(StandardCharsets.UTF_8) : null;
        this.clock = clock;
    }

    /** GET /api/jobs?status=NEW&city=noida&maxExperience=1&hasEmail=true&page=0&size=20 (newest first). */
    @GetMapping
    ResponseEntity<Map<String, Object>> list(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                             @RequestParam(required = false) JobStatus status,
                                             @RequestParam(required = false) String city,
                                             @RequestParam(required = false) Integer maxExperience,
                                             @RequestParam(required = false) Boolean hasEmail,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        requireAdmin(key);
        int p = Math.max(0, page);
        int s = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        JobStore.Page result = store.find(new JobStore.Filter(status, city, maxExperience, hasEmail), p, s);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("page", p);
        body.put("size", s);
        body.put("total", result.total());
        body.put("jobs", result.jobs());
        return ResponseEntity.ok(body);
    }

    /** PATCH /api/jobs/{id}/status with {"status":"APPLIED"}. */
    @PatchMapping("/{id}/status")
    ResponseEntity<Job> setStatus(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                  @PathVariable String id, @RequestBody StatusRequest request) {
        requireAdmin(key);
        if (request == null || request.status() == null) {
            throw new JobSearchException(HttpStatus.BAD_REQUEST, "status must be NEW, APPLIED or REJECTED");
        }
        return store.setStatus(id, request.status(), clock.instant())
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new JobSearchException(HttpStatus.NOT_FOUND, "No job with that id"));
    }

    /** POST /api/jobs/search/run with {"query":"java developer in noida","workFromHome":false}. Uses 1 request. */
    @PostMapping("/search/run")
    ResponseEntity<JobSearchService.Result> run(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                @RequestBody JobSearchProperties.Search search) {
        requireAdmin(key);
        if (search == null || !StringUtils.hasText(search.query()) || search.query().length() > 200) {
            throw new JobSearchException(HttpStatus.BAD_REQUEST, "Give a search query (up to 200 characters)");
        }
        return ResponseEntity.ok(service.runOne(search));
    }

    /** GET /api/jobs/usage: requests used today and this month. */
    @GetMapping("/usage")
    ResponseEntity<RequestLimiter.Usage> usage(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return ResponseEntity.ok(limiter.usage());
    }

    private void requireAdmin(String key) {
        if (adminKey == null) {
            throw new JobSearchException(HttpStatus.SERVICE_UNAVAILABLE, "Jobs are not set up (admin key)");
        }
        if (key == null || !MessageDigest.isEqual(adminKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new JobSearchException(HttpStatus.UNAUTHORIZED, "Missing or wrong X-Admin-Key");
        }
    }

    record StatusRequest(JobStatus status) {
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @RestControllerAdvice(assignableTypes = JobController.class)
    static class Errors {

        @ExceptionHandler(JobSearchException.class)
        ResponseEntity<Map<String, String>> refused(JobSearchException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }

        @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
        ResponseEntity<Map<String, String>> badInput(Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message",
                    "Check your input: status must be NEW, APPLIED or REJECTED, and numbers must be whole numbers."));
        }
    }
}
