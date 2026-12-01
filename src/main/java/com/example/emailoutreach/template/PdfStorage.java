package com.example.emailoutreach.template;

import java.time.Duration;
import java.util.Optional;

/**
 * Where template PDFs are kept. Implemented with S3; tests use an in-memory fake.
 */
public interface PdfStorage {

    boolean enabled();

    void put(String key, byte[] pdf);

    /** Size in bytes, or empty when there is no file at this key. */
    Optional<Long> size(String key);

    /** The first bytes of the file, to check it really is a PDF. */
    byte[] head(String key, int bytes);

    byte[] get(String key);

    /** A link that opens the file for a short time, for previews. */
    String temporaryLink(String key, Duration validFor);
}
