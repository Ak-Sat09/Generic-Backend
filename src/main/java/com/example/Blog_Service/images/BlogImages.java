package com.example.Blog_Service.images;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Cover images in S3. The browser uploads straight to S3 with a link signed here, so the file never passes
 * through this server. Signing needs no call to AWS. Each image is stored as {@code blogs/<userId>/<uuid>.<ext>}.
 */
@Component
@EnableConfigurationProperties(BlogImageProperties.class)
public class BlogImages {

    private static final Logger log = LoggerFactory.getLogger(BlogImages.class);
    private static final Map<String, String> TYPES = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "image/gif", "gif");
    private static final Pattern KEY = Pattern.compile("^blogs/(\\d+)/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(?:jpg|png|webp|gif)$");

    private final BlogImageProperties properties;
    private volatile S3Presigner presigner;

    @org.springframework.beans.factory.annotation.Autowired
    public BlogImages(BlogImageProperties properties) {
        this.properties = properties;
    }

    /** For tests: a presigner with fixed keys. */
    BlogImages(BlogImageProperties properties, S3Presigner presigner) {
        this.properties = properties;
        this.presigner = presigner;
    }

    public boolean enabled() {
        return StringUtils.hasText(properties.bucket());
    }

    /** A link the browser can PUT one image to, for the next few minutes. */
    public UploadLink uploadLink(Long userId, String contentType, long size) {
        // 1. Uploads switched off (no bucket in the settings)
        if (!enabled()) {
            log.info("Image upload refused for user {}: uploads are off (blog-images.bucket is empty)", userId);
            throw new ImageException(HttpStatus.SERVICE_UNAVAILABLE, "Image uploads are not set up yet");
        }
        // 2. Only images
        String type = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        String ext = TYPES.get(type);
        if (ext == null) {
            log.info("Image upload refused for user {}: '{}' is not an image (only JPG, PNG, WEBP, GIF)", userId, contentType);
            throw new ImageException(HttpStatus.BAD_REQUEST, "Only JPG, PNG, WEBP or GIF images can be uploaded");
        }
        // 3. Not empty, not too big
        if (size <= 0 || size > properties.maxBytes()) {
            log.info("Image upload refused for user {}: size {} KB, the limit is {} KB", userId, size / 1024, properties.maxBytes() / 1024);
            throw new ImageException(HttpStatus.BAD_REQUEST, "Image must be at most " + properties.maxBytes() / 1024 + " KB");
        }
        // 4. A new file name in the user's own folder, then sign the link (done here, no call to S3).
        //    Type and size are part of the signature, so S3 accepts only this exact file.
        String key = "blogs/" + userId + "/" + UUID.randomUUID() + "." + ext;
        try {
            var signed = presigner().presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(properties.uploadTtl())
                    .putObjectRequest(PutObjectRequest.builder()
                            .bucket(properties.bucket()).key(key).contentType(type).contentLength(size).build())
                    .build());
            log.info("Image upload link given to user {}: {} ({} KB, {}), works for {} min",
                    userId, key, Math.max(1, size / 1024), type, properties.uploadTtl().toMinutes());
            return new UploadLink(signed.url().toString(), key, type, signed.expiration());
        } catch (SdkException e) {
            log.warn("Image upload link FAILED for user {}: {}", userId, reason(e));
            throw new ImageException(HttpStatus.SERVICE_UNAVAILABLE, "Image uploads are not available right now");
        }
    }

    /** A short, plain reason instead of the AWS SDK's very long message. */
    static String reason(SdkException e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("Unable to load credentials")) {
            return "the server has no AWS permission. Attach the IAM role 'chronicle-backend-role' to the EC2 server "
                    + "(or set AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY).";
        }
        return m.length() > 200 ? m.substring(0, 200) + "..." : m;
    }

    /** True when the key is one of ours. With {@code userId}, it must also be that user's upload. */
    public boolean isOurKey(String key, Long userId) {
        if (key == null) return false;
        var m = KEY.matcher(key);
        return m.matches() && (userId == null || m.group(1).equals(String.valueOf(userId)));
    }

    /** A short-lived link to show the image, or null when there is no image or uploads are off. */
    public String viewUrl(String key) {
        if (!enabled() || !isOurKey(key, null)) return null;
        try {
            return presigner().presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(properties.viewTtl())
                    .getObjectRequest(GetObjectRequest.builder().bucket(properties.bucket()).key(key).build())
                    .build()).url().toString();
        } catch (SdkException e) {
            // The story still loads, just without its image
            log.warn("Image view link FAILED for {}: {}", key, reason(e));
            return null;
        }
    }

    private S3Presigner presigner() {
        S3Presigner p = presigner;
        if (p == null) {
            synchronized (this) {
                if (presigner == null) presigner = S3Presigner.builder().region(Region.of(properties.region())).build();
                p = presigner;
            }
        }
        return p;
    }

    /** The browser PUTs the file to {@code uploadUrl} with header Content-Type = {@code contentType}, then saves {@code key} on the blog. */
    public record UploadLink(String uploadUrl, String key, String contentType, Instant expiresAt) {
    }

    public static class ImageException extends RuntimeException {
        private final HttpStatus status;

        public ImageException(HttpStatus status, String message) {
            super(message);
            this.status = status;
        }

        public HttpStatus getStatus() {
            return status;
        }
    }
}
