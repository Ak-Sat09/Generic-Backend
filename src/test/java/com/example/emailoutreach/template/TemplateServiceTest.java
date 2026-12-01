package com.example.emailoutreach.template;

import com.example.emailoutreach.template.TemplateService.TemplateText;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateServiceTest {

    private static final byte[] PDF = "%PDF-1.7 resume".getBytes(StandardCharsets.US_ASCII);
    private static final TemplateText TEXT = new TemplateText("Java Developer", "Application for Java Developer", "Hi, I'm Anmol...");

    private final FakeStorage storage = new FakeStorage(true);
    private final FakeStore store = new FakeStore();
    private final TemplateService service = new TemplateService(store, storage, "anmol-outreach-files",
            Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void uploadedPdfGoesToTheBucketUnderTheTemplate() {
        EmailTemplate created = service.createWithUpload(TEXT, "Anmol Resume.pdf", PDF);

        assertThat(created.version()).isEqualTo(1);
        assertThat(created.active()).isTrue();
        assertThat(created.pdf().bucket()).isEqualTo("anmol-outreach-files");
        assertThat(created.pdf().key()).startsWith("templates/" + created.id() + "/v1-").endsWith(".pdf");
        assertThat(created.pdf().fileName()).isEqualTo("Anmol Resume.pdf");
        assertThat(storage.files).containsKey(created.pdf().key());
    }

    @Test
    void handUploadedPdfIsCheckedThenLinked() {
        storage.files.put("manual/resume-dec.pdf", PDF);

        EmailTemplate created = service.createWithExistingPdf(TEXT, "/manual/resume-dec.pdf", null);

        assertThat(created.pdf().key()).isEqualTo("manual/resume-dec.pdf");
        assertThat(created.pdf().fileName()).isEqualTo("resume-dec.pdf");
        assertThat(created.pdf().size()).isEqualTo(PDF.length);
    }

    @Test
    void refusesMissingFilesAndNonPdfs() {
        storage.files.put("manual/photo.pdf", "GIF89a".getBytes(StandardCharsets.US_ASCII));

        assertStatus(() -> service.createWithExistingPdf(TEXT, "manual/missing.pdf", null), HttpStatus.BAD_REQUEST, "No file");
        assertStatus(() -> service.createWithExistingPdf(TEXT, "manual/photo.pdf", null), HttpStatus.BAD_REQUEST, "not a PDF");
        assertStatus(() -> service.createWithExistingPdf(TEXT, "manual/notes.txt", null), HttpStatus.BAD_REQUEST, ".pdf");
        assertStatus(() -> service.createWithUpload(TEXT, "x.pdf", "hello".getBytes(StandardCharsets.US_ASCII)), HttpStatus.BAD_REQUEST, "not a PDF");
    }

    @Test
    void newPdfGetsANewKeyAndKeepsTheOldFile() {
        EmailTemplate v1 = service.createWithUpload(TEXT, "resume.pdf", PDF);

        EmailTemplate v2 = service.update(v1.id(), new TemplateText(null, "New subject", null), null, PDF, null);

        assertThat(v2.version()).isEqualTo(2);
        assertThat(v2.subject()).isEqualTo("New subject");
        assertThat(v2.body()).isEqualTo(TEXT.body());
        assertThat(v2.pdf().key()).contains("/v2-").isNotEqualTo(v1.pdf().key());
        assertThat(storage.files).containsKeys(v1.pdf().key(), v2.pdf().key());
    }

    @Test
    void textOnlyUpdateKeepsThePdf() {
        EmailTemplate v1 = service.createWithUpload(TEXT, "resume.pdf", PDF);

        EmailTemplate v2 = service.update(v1.id(), new TemplateText("Renamed", null, null), null, null, null);

        assertThat(v2.name()).isEqualTo("Renamed");
        assertThat(v2.pdf()).isEqualTo(v1.pdf());
    }

    @Test
    void validatesText() {
        assertStatus(() -> service.createWithUpload(new TemplateText("", "s", "b"), "r.pdf", PDF), HttpStatus.BAD_REQUEST, "name");
        assertStatus(() -> service.createWithUpload(new TemplateText("n", "x".repeat(201), "b"), "r.pdf", PDF), HttpStatus.BAD_REQUEST, "subject");
    }

    @Test
    void cannotSendBothAFileAndAKey() {
        EmailTemplate v1 = service.createWithUpload(TEXT, "resume.pdf", PDF);

        assertStatus(() -> service.update(v1.id(), new TemplateText(null, null, null), null, PDF, "manual/x.pdf"), HttpStatus.BAD_REQUEST, "not both");
    }

    @Test
    void offWhenNoBucketIsSet() {
        TemplateService off = new TemplateService(store, new FakeStorage(false), null, Clock.systemUTC());

        assertStatus(() -> off.createWithUpload(TEXT, "r.pdf", PDF), HttpStatus.SERVICE_UNAVAILABLE, "not set up");
    }

    @Test
    void turningOffKeepsTheTemplate() {
        EmailTemplate v1 = service.createWithUpload(TEXT, "resume.pdf", PDF);

        assertThat(service.setActive(v1.id(), false).active()).isFalse();
        assertThat(service.get(v1.id()).pdf()).isEqualTo(v1.pdf());
        assertStatus(() -> service.get("nope"), HttpStatus.NOT_FOUND, "not found");
    }

    @Test
    void cleansAttachmentNames() {
        assertThat(TemplateService.cleanFileName("C:\\Users\\anmol\\My Resume (final).PDF")).isEqualTo("My Resume _final_.PDF");
        assertThat(TemplateService.cleanFileName("../../etc/passwd")).isEqualTo("passwd.pdf");
        assertThat(TemplateService.cleanFileName(null)).isEqualTo("attachment.pdf");
    }

    private static void assertStatus(Runnable call, HttpStatus status, String messagePart) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(OutreachException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getMessage()).contains(messagePart);
        });
    }

    static final class FakeStorage implements PdfStorage {
        final Map<String, byte[]> files = new HashMap<>();
        private final boolean enabled;

        FakeStorage(boolean enabled) {
            this.enabled = enabled;
        }

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public void put(String key, byte[] pdf) {
            files.put(key, pdf);
        }

        @Override
        public Optional<Long> size(String key) {
            return Optional.ofNullable(files.get(key)).map(f -> (long) f.length);
        }

        @Override
        public byte[] head(String key, int bytes) {
            byte[] file = files.get(key);
            return Arrays.copyOf(file, Math.min(bytes, file.length));
        }

        @Override
        public byte[] get(String key) {
            return files.get(key);
        }

        @Override
        public String temporaryLink(String key, Duration validFor) {
            return "https://example/" + key;
        }
    }

    static final class FakeStore implements TemplateStore {
        private final Map<String, EmailTemplate> templates = new HashMap<>();
        private int next = 1;

        @Override
        public String newId() {
            return "t" + next++;
        }

        @Override
        public EmailTemplate save(EmailTemplate template) {
            templates.put(template.id(), template);
            return template;
        }

        @Override
        public Optional<EmailTemplate> find(String id) {
            return Optional.ofNullable(templates.get(id));
        }

        @Override
        public List<EmailTemplate> findAll() {
            return new ArrayList<>(templates.values());
        }
    }
}
