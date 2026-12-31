package com.example.Blog_Service.images;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code blog-images:}. Images go straight from the browser to S3 through a short-lived upload link;
 * the server only signs links. AWS permission comes from the default chain (the EC2 role, or keys in the
 * environment), so nothing secret is in this file.
 *
 * @param bucket   S3 bucket; empty turns image uploads off
 * @param maxBytes biggest image allowed
 * @param uploadTtl how long an upload link works
 * @param viewTtl  how long a link to show an image works
 */
@ConfigurationProperties(prefix = "blog-images")
public record BlogImageProperties(String bucket, String region, long maxBytes, Duration uploadTtl, Duration viewTtl) {

    public BlogImageProperties {
        region = region == null || region.isBlank() ? "eu-north-1" : region;
        maxBytes = maxBytes <= 0 ? 2L * 1024 * 1024 : maxBytes;
        uploadTtl = uploadTtl == null ? Duration.ofMinutes(5) : uploadTtl;
        viewTtl = viewTtl == null ? Duration.ofHours(1) : viewTtl;
    }
}
