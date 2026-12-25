package com.example.emailoutreach.contact;

import com.example.emailoutreach.EmailOutreachProperties;
import com.example.emailoutreach.template.OutreachException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Companies with how many contacts are in each status. Needs the X-Admin-Key header
 * (EMAIL_OUTREACH_ADMIN_KEY); with no key configured, it is off.
 */
@RestController
@RequestMapping("/api/contacts")
class ContactController {

    private final CompanySearch search;
    private final ContactStore store;
    private final ClickLookup clicks;
    private final java.time.Clock clock;
    private final byte[] adminKey;

    @org.springframework.beans.factory.annotation.Autowired
    ContactController(CompanySearch search, ContactStore store, ClickLookup clicks, EmailOutreachProperties properties) {
        this(search, store, clicks, properties, java.time.Clock.systemUTC());
    }

    ContactController(CompanySearch search, ContactStore store, ClickLookup clicks, EmailOutreachProperties properties, java.time.Clock clock) {
        this.search = search;
        this.store = store;
        this.clicks = clicks;
        this.clock = clock;
        this.adminKey = StringUtils.hasText(properties.adminKey()) ? properties.adminKey().getBytes(StandardCharsets.UTF_8) : null;
    }

    /**
     * GET /api/contacts/companies?q=airtel&status=FAILED,RESPONDED&sort=failed
     *
     * @param q      company name (partial words and small typos are fine); empty lists all
     * @param status comma-separated statuses; only companies with at least one of them
     * @param sort   relevance, name, total, sent, responded or failed
     */
    @GetMapping("/companies")
    ResponseEntity<Map<String, Object>> companies(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                  @RequestParam(required = false) String q,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String sort) {
        requireAdmin(key);
        Set<String> statuses = status == null ? Set.of() : Arrays.stream(status.split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        CompanySearch.Result result = search.find(q, statuses, sort);

        List<Map<String, Object>> companies = result.companies().stream().map(c -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("companyName", c.companyName());
            row.put("total", c.total());
            row.put("statuses", c.statuses());
            if (c.score() != null) row.put("score", c.score());
            return row;
        }).toList();
        Map<String, Long> totals = new LinkedHashMap<>(MongoContactStore.emptyStatuses());
        result.companies().forEach(c -> c.statuses().forEach((s, n) -> totals.merge(s, n, Long::sum)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", result.query());
        body.put("search", result.engine());
        body.put("count", companies.size());
        body.put("totals", totals);
        body.put("companies", companies);
        return ResponseEntity.ok(body);
    }

    /**
     * GET /api/contacts/activity?hours=24: people emailed, delivered, failed, replied and companies
     * in the last {@code hours} (1 to 720, default 24).
     */
    @GetMapping("/activity")
    ResponseEntity<Map<String, Object>> activity(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                 @RequestParam(defaultValue = "24") int hours) {
        requireAdmin(key);
        int window = Math.max(1, Math.min(hours, 720));
        java.time.Instant since = clock.instant().minus(java.time.Duration.ofHours(window));
        ContactStore.Activity a = store.activitySince(since);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("hours", window);
        body.put("since", since.toString());
        body.put("sent", a.sent());
        body.put("delivered", a.delivered());
        body.put("failed", a.failed());
        body.put("replied", a.replied());
        body.put("companies", a.companies());
        return ResponseEntity.ok(body);
    }

    static final int LIST_LIMIT = 500;

    /**
     * GET /api/contacts/activity/list?hours=24&type=failed: the people behind one number of the strip.
     * type is sent, delivered, failed, replied or companies. At most 500 rows, newest first.
     */
    @GetMapping("/activity/list")
    ResponseEntity<Map<String, Object>> activityList(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                     @RequestParam(defaultValue = "24") int hours,
                                                     @RequestParam String type) {
        requireAdmin(key);
        int window = Math.max(1, Math.min(hours, 720));
        java.time.Instant since = clock.instant().minus(java.time.Duration.ofHours(window));
        String t = type.trim().toLowerCase(Locale.ROOT);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("hours", window);
        body.put("type", t);
        if (t.equals("companies")) {
            List<ContactStore.CompanyActivity> rows = store.companiesSince(since, LIST_LIMIT);
            body.put("count", rows.size());
            body.put("companies", rows);
            return ResponseEntity.ok(body);
        }
        ContactStore.ActivityGroup group;
        try {
            group = ContactStore.ActivityGroup.valueOf(t.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "type must be sent, delivered, failed, replied or companies");
        }
        List<Map<String, Object>> rows = store.contactsSince(since, group, LIST_LIMIT).stream().map(ContactController::row).toList();
        body.put("count", rows.size());
        body.put("contacts", rows);
        return ResponseEntity.ok(body);
    }

    /** GET /api/contacts/company?name=Wipro: everyone you emailed at that company, newest first. */
    @GetMapping("/company")
    ResponseEntity<Map<String, Object>> company(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                @RequestParam String name) {
        requireAdmin(key);
        if (name.isBlank() || name.length() > 200) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "Give a company name");
        }
        List<EmailContact> people = store.contactsOfCompany(name, LIST_LIMIT);
        Map<String, java.util.Set<String>> clicked = clicks.realClicks(people.stream().map(EmailContact::getEmail).toList());
        List<Map<String, Object>> rows = people.stream().map(c -> {
            Map<String, Object> row = row(c);
            row.put("clicked", clicked.getOrDefault(c.getEmail(), java.util.Set.of()));
            return row;
        }).toList();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("companyName", name);
        body.put("count", rows.size());
        body.put("contacts", rows);
        return ResponseEntity.ok(body);
    }

    private static Map<String, Object> row(EmailContact c) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("email", c.getEmail());
        row.put("companyName", c.getCompanyName());
        row.put("status", c.getStatus() == null ? null : c.getStatus().name());
        row.put("sentCount", c.getSentCount());
        row.put("lastSentAt", c.getLastSentAt());
        row.put("respondedAt", c.getRespondedAt());
        row.put("failReason", c.getFailReason());
        row.put("failCode", c.getFailCode());
        return row;
    }

    private void requireAdmin(String key) {
        if (adminKey == null) {
            throw new OutreachException(HttpStatus.SERVICE_UNAVAILABLE, "Contacts are not set up (EMAIL_OUTREACH_ADMIN_KEY)");
        }
        if (key == null || !MessageDigest.isEqual(adminKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new OutreachException(HttpStatus.UNAUTHORIZED, "Missing or wrong X-Admin-Key");
        }
    }
}
