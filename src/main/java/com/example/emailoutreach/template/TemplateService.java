package com.example.emailoutreach.template;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * The master list of email templates. A PDF arrives in one of two ways: uploaded through the API (the
 * server stores it in S3), or uploaded by hand in the S3 console and then linked by its key (the server
 * checks it exists and is a real PDF). A new PDF never replaces an old file; it gets a new key.
 */
@Service
public class TemplateService {

    static final long MAX_PDF_BYTES = 10L * 1024 * 1024;
    static final Duration PREVIEW_LINK = Duration.ofMinutes(5);
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final TemplateStore store;
    private final PdfStorage storage;
    private final String bucket;
    private final Clock clock;

    @Autowired
    TemplateService(TemplateStore store, PdfStorage storage, com.example.emailoutreach.EmailOutreachProperties properties) {
        this(store, storage, properties.storage() == null ? null : properties.storage().bucket(), Clock.systemUTC());
    }

    TemplateService(TemplateStore store, PdfStorage storage, String bucket, Clock clock) {
        this.store = store;
        this.storage = storage;
        this.bucket = bucket;
        this.clock = clock;
    }

    /** New template with a PDF uploaded in the request. */
    public EmailTemplate createWithUpload(TemplateText text, String fileName, byte[] pdf) {
        String id = store.newId();
        return store.save(build(id, text, uploadPdf(id, 1, fileName, pdf), 1, clock.instant(), clock.instant(), true));
    }

    /** New template that points to a PDF already uploaded to the bucket by hand. */
    public EmailTemplate createWithExistingPdf(TemplateText text, String pdfKey, String fileName) {
        String id = store.newId();
        return store.save(build(id, text, linkPdf(pdfKey, fileName), 1, clock.instant(), clock.instant(), true));
    }

    /**
     * Changes text and/or the PDF. Fields left null stay as they are. Give either a new upload or the key
     * of a file already in the bucket, not both.
     */
    public EmailTemplate update(String id, TemplateText changes, String fileName, byte[] upload, String existingKey) {
        if (upload != null && StringUtils.hasText(existingKey)) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "Send either a PDF file or a pdfKey, not both");
        }
        EmailTemplate current = get(id);
        int version = current.version() + 1;
        TemplateText text = new TemplateText(
                firstNonNull(changes.name(), current.name()),
                firstNonNull(changes.subject(), current.subject()),
                firstNonNull(changes.body(), current.body()));
        String keepName = StringUtils.hasText(fileName) ? fileName : current.pdf().fileName();
        EmailTemplate.Pdf pdf = upload != null ? uploadPdf(id, version, keepName, upload)
                : StringUtils.hasText(existingKey) ? linkPdf(existingKey, keepName)
                : renamed(current.pdf(), keepName);
        return store.save(build(id, text, pdf, version, current.createdAt(), clock.instant(), current.active()));
    }

    public EmailTemplate setActive(String id, boolean active) {
        EmailTemplate current = get(id);
        return store.save(new EmailTemplate(current.id(), current.name(), current.subject(), current.body(), current.pdf(),
                active, current.version(), current.createdAt(), clock.instant()));
    }

    public List<EmailTemplate> list() {
        return store.findAll();
    }

    public EmailTemplate get(String id) {
        return store.find(id).orElseThrow(() -> new OutreachException(HttpStatus.NOT_FOUND, "Template not found"));
    }

    public String previewLink(String id) {
        return storage.temporaryLink(get(id).pdf().key(), PREVIEW_LINK);
    }

    private EmailTemplate.Pdf uploadPdf(String id, int version, String fileName, byte[] pdf) {
        requireStorage();
        requirePdf(pdf.length, Arrays.copyOf(pdf, Math.min(pdf.length, PDF_MAGIC.length)));
        String key = "templates/" + id + "/v" + version + "-" + UUID.randomUUID().toString().substring(0, 8) + ".pdf";
        storage.put(key, pdf);
        return new EmailTemplate.Pdf(bucket, key, cleanFileName(fileName), pdf.length);
    }

    private EmailTemplate.Pdf linkPdf(String rawKey, String fileName) {
        requireStorage();
        String key = rawKey.trim().replaceFirst("^/+", "");
        if (!key.toLowerCase().endsWith(".pdf") || key.contains("..")) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "pdfKey must be the path of a .pdf file in the bucket");
        }
        long size = storage.size(key).orElseThrow(() -> new OutreachException(HttpStatus.BAD_REQUEST,
                "No file at '" + key + "' in the bucket. Upload it first, then use its exact path"));
        requirePdf(size, storage.head(key, PDF_MAGIC.length));
        String name = StringUtils.hasText(fileName) ? fileName : key.substring(key.lastIndexOf('/') + 1);
        return new EmailTemplate.Pdf(bucket, key, cleanFileName(name), size);
    }

    private void requireStorage() {
        if (!storage.enabled()) {
            throw new OutreachException(HttpStatus.SERVICE_UNAVAILABLE, "PDF storage is not set up (EMAIL_OUTREACH_BUCKET)");
        }
    }

    private static void requirePdf(long size, byte[] firstBytes) {
        if (size == 0 || size > MAX_PDF_BYTES) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "The PDF must be between 1 byte and 10 MB");
        }
        if (!Arrays.equals(firstBytes, PDF_MAGIC)) {
            throw new OutreachException(HttpStatus.BAD_REQUEST, "The file is not a PDF");
        }
    }

    private static EmailTemplate build(String id, TemplateText text, EmailTemplate.Pdf pdf, int version,
                                       Instant createdAt, Instant updatedAt, boolean active) {
        text.validate();
        return new EmailTemplate(id, text.name().trim(), text.subject().trim(), text.body(), pdf, active, version, createdAt, updatedAt);
    }

    private static EmailTemplate.Pdf renamed(EmailTemplate.Pdf pdf, String fileName) {
        return new EmailTemplate.Pdf(pdf.bucket(), pdf.key(), cleanFileName(fileName), pdf.size());
    }

    /** Safe attachment name: no paths or odd characters, always ending in .pdf. */
    static String cleanFileName(String raw) {
        String name = raw == null ? "" : raw.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (name.isEmpty() || name.equals(".pdf")) {
            name = "attachment.pdf";
        }
        if (!name.toLowerCase().endsWith(".pdf")) {
            name = name + ".pdf";
        }
        return name.length() > 120 ? name.substring(name.length() - 120) : name;
    }

    private static String firstNonNull(String change, String current) {
        return change != null ? change : current;
    }

    public record TemplateText(String name, String subject, String body) {

        void validate() {
            check(name, 1, 100, "name");
            check(subject, 1, 200, "subject");
            check(body, 1, 10_000, "body");
        }

        private static void check(String value, int min, int max, String field) {
            int length = value == null ? 0 : value.trim().length();
            if (length < min || length > max) {
                throw new OutreachException(HttpStatus.BAD_REQUEST, field + " must be " + min + " to " + max + " characters");
            }
        }
    }
}
