package com.example.emailoutreach.template;

import com.example.emailoutreach.EmailOutreachProperties;
import com.example.emailoutreach.template.TemplateService.TemplateText;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/**
 * Manage email templates. Every call needs the X-Admin-Key header; with no key configured, the endpoints are off.
 */
@RestController
@RequestMapping("/api/outreach/templates")
class TemplateController {

    private final TemplateService templates;
    private final byte[] adminKey;

    TemplateController(TemplateService templates, EmailOutreachProperties properties) {
        this.templates = templates;
        this.adminKey = StringUtils.hasText(properties.adminKey()) ? properties.adminKey().getBytes(StandardCharsets.UTF_8) : null;
    }

    /** Create with a PDF upload: multipart form with name, subject, body and pdf. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<OutreachResponse> createWithUpload(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                      @RequestParam String name, @RequestParam String subject, @RequestParam String body,
                                                      @RequestPart("pdf") MultipartFile pdf) {
        requireAdmin(key);
        EmailTemplate created = templates.createWithUpload(new TemplateText(name, subject, body), pdf.getOriginalFilename(), bytes(pdf));
        return ResponseEntity.status(HttpStatus.CREATED).body(OutreachResponse.ok("Template created", created));
    }

    /** Create with a PDF already uploaded to the bucket by hand: JSON with name, subject, body, pdfKey and optional fileName. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OutreachResponse> createWithExistingPdf(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                           @RequestBody ExistingPdfRequest request) {
        requireAdmin(key);
        if (!StringUtils.hasText(request.pdfKey())) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "pdfKey is required");
        }
        EmailTemplate created = templates.createWithExistingPdf(new TemplateText(request.name(), request.subject(), request.body()),
                request.pdfKey(), request.fileName());
        return ResponseEntity.status(HttpStatus.CREATED).body(OutreachResponse.ok("Template created", created));
    }

    /** Change any of name, subject, body; optionally a new pdf file or a pdfKey. Multipart, every field optional. */
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<OutreachResponse> update(@RequestHeader(value = "X-Admin-Key", required = false) String key, @PathVariable String id,
                                            @RequestParam(required = false) String name, @RequestParam(required = false) String subject,
                                            @RequestParam(required = false) String body, @RequestParam(required = false) String pdfKey,
                                            @RequestParam(required = false) String fileName,
                                            @RequestPart(value = "pdf", required = false) MultipartFile pdf) {
        requireAdmin(key);
        boolean hasUpload = pdf != null && !pdf.isEmpty();
        EmailTemplate updated = templates.update(id, new TemplateText(name, subject, body),
                hasUpload && !StringUtils.hasText(fileName) ? pdf.getOriginalFilename() : fileName,
                hasUpload ? bytes(pdf) : null, pdfKey);
        return ResponseEntity.ok(OutreachResponse.ok("Template updated", updated));
    }

    @GetMapping
    ResponseEntity<OutreachResponse> list(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<EmailTemplate> all = templates.list();
        return ResponseEntity.ok(OutreachResponse.ok(all.size() + " templates", all));
    }

    @GetMapping("/{id}")
    ResponseEntity<OutreachResponse> get(@RequestHeader(value = "X-Admin-Key", required = false) String key, @PathVariable String id) {
        requireAdmin(key);
        return ResponseEntity.ok(OutreachResponse.ok("Template", templates.get(id)));
    }

    /** A link that opens the PDF for 5 minutes. */
    @GetMapping("/{id}/pdf")
    ResponseEntity<OutreachResponse> preview(@RequestHeader(value = "X-Admin-Key", required = false) String key, @PathVariable String id) {
        requireAdmin(key);
        return ResponseEntity.ok(OutreachResponse.ok("Link works for 5 minutes", Map.of("url", templates.previewLink(id))));
    }

    /** Turns the template off; nothing is deleted, so past emails still point to it. */
    @DeleteMapping("/{id}")
    ResponseEntity<OutreachResponse> deactivate(@RequestHeader(value = "X-Admin-Key", required = false) String key, @PathVariable String id) {
        requireAdmin(key);
        return ResponseEntity.ok(OutreachResponse.ok("Template turned off", templates.setActive(id, false)));
    }

    @PostMapping("/{id}/activate")
    ResponseEntity<OutreachResponse> activate(@RequestHeader(value = "X-Admin-Key", required = false) String key, @PathVariable String id) {
        requireAdmin(key);
        return ResponseEntity.ok(OutreachResponse.ok("Template turned on", templates.setActive(id, true)));
    }

    private void requireAdmin(String key) {
        if (adminKey == null) {
            throw new OutreachException(HttpStatus.SERVICE_UNAVAILABLE, "Template admin is not set up (EMAIL_OUTREACH_ADMIN_KEY)");
        }
        if (key == null || !MessageDigest.isEqual(adminKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new OutreachException(HttpStatus.UNAUTHORIZED, "Missing or wrong X-Admin-Key");
        }
    }

    private static byte[] bytes(MultipartFile file) {
        if (file.getSize() > TemplateService.MAX_PDF_BYTES) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "The PDF must be at most 10 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "Could not read the uploaded file");
        }
    }

    record ExistingPdfRequest(String name, String subject, String body, String pdfKey, String fileName) {
    }
}
