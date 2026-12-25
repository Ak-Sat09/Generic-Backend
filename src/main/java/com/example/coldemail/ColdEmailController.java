package com.example.coldemail;

import com.example.emailoutreach.EmailOutreachProperties;
import com.example.emailoutreach.template.OutreachException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
class ColdEmailController {

    private final ColdEmailService service;
    private final LinkTracker tracker;
    private final byte[] adminKey;

    ColdEmailController(ColdEmailService service, LinkTracker tracker, EmailOutreachProperties outreach) {
        this.service = service;
        this.tracker = tracker;
        this.adminKey = StringUtils.hasText(outreach.adminKey()) ? outreach.adminKey().getBytes(StandardCharsets.UTF_8) : null;
    }

    /**
     * POST /api/cold-email/run?dryRun=true (X-Admin-Key). Dry run (the default) shows who would get which
     * email and why others are skipped, and sends nothing. dryRun=false sends for real, same as 9 AM.
     */
    @PostMapping("/api/cold-email/run")
    ResponseEntity<ColdEmailService.Report> run(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                @RequestParam(defaultValue = "true") boolean dryRun) {
        if (adminKey == null) throw new OutreachException(HttpStatus.SERVICE_UNAVAILABLE, "Not set up (EMAIL_OUTREACH_ADMIN_KEY)");
        if (key == null || !MessageDigest.isEqual(adminKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new OutreachException(HttpStatus.UNAUTHORIZED, "Missing or wrong X-Admin-Key");
        }
        return ResponseEntity.ok(service.run(dryRun));
    }

    /**
     * POST /api/links/{token}/click with {"userAgent":"..."}: called by the /r/ page on Vercel. Saves the click
     * and answers where to send the visitor. Tokens are random, so no key is needed.
     */
    @PostMapping("/api/links/{token}/click")
    ResponseEntity<Map<String, String>> click(@PathVariable String token, @RequestBody(required = false) ClickRequest body) {
        return tracker.click(token, body == null ? null : body.userAgent())
                .map(target -> ResponseEntity.ok(Map.of("target", target)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Unknown link")));
    }

    record ClickRequest(String userAgent) {
    }

    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
    @org.springframework.web.bind.annotation.RestControllerAdvice(assignableTypes = ColdEmailController.class)
    static class Errors {

        @org.springframework.web.bind.annotation.ExceptionHandler(OutreachException.class)
        ResponseEntity<Map<String, String>> refused(OutreachException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
    }
}
