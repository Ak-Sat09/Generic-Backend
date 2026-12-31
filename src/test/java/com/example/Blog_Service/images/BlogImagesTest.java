package com.example.Blog_Service.images;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BlogImagesTest {

    private static final S3Presigner PRESIGNER = S3Presigner.builder()
            .region(Region.EU_NORTH_1)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("AKIATESTTESTTEST", "secret")))
            .build();
    private static final BlogImageProperties PROPS =
            new BlogImageProperties("chronicle-blog-images-ak", null, 0, null, Duration.ofHours(1));

    private final BlogImages images = new BlogImages(PROPS, PRESIGNER);

    @Test
    void signsAFiveMinuteUploadLinkForOneImageInTheUsersFolder() {
        BlogImages.UploadLink link = images.uploadLink(42L, "image/JPEG", 150_000);

        assertThat(link.key()).matches("blogs/42/[0-9a-f-]{36}\\.jpg");
        assertThat(link.contentType()).isEqualTo("image/jpeg");
        assertThat(link.uploadUrl())
                .startsWith("https://chronicle-blog-images-ak.s3.eu-north-1.amazonaws.com/" + link.key())
                .contains("X-Amz-Expires=300")
                .contains("content-type")
                .contains("content-length"); // S3 refuses a file of another size or type
        assertThat(images.isOurKey(link.key(), 42L)).isTrue();
        assertThat(images.isOurKey(link.key(), 7L)).isFalse(); // someone else's upload
    }

    @Test
    void refusesOtherFilesAndBigImages() {
        assertThatThrownBy(() -> images.uploadLink(42L, "application/pdf", 1000))
                .isInstanceOf(BlogImages.ImageException.class).hasMessageContaining("JPG, PNG");
        assertThatThrownBy(() -> images.uploadLink(42L, "image/png", 3 * 1024 * 1024))
                .isInstanceOf(BlogImages.ImageException.class).hasMessageContaining("2048 KB");
        assertThatThrownBy(() -> images.uploadLink(42L, "image/png", 0)).isInstanceOf(BlogImages.ImageException.class);
    }

    @Test
    void viewLinksOnlyForOurKeys() {
        assertThat(images.viewUrl(null)).isNull();
        assertThat(images.viewUrl("../../etc/passwd")).isNull();
        String key = images.uploadLink(42L, "image/webp", 1000).key();
        assertThat(images.viewUrl(key)).contains(key).contains("X-Amz-Expires=3600");
    }

    @Test
    void missingAwsPermissionGetsAPlainReason() {
        var e = software.amazon.awssdk.core.exception.SdkClientException.create(
                "Unable to load credentials from any of the providers in the chain AwsCredentialsProviderChain(...)");
        assertThat(BlogImages.reason(e)).contains("no AWS permission").contains("chronicle-backend-role");
        assertThat(BlogImages.reason(software.amazon.awssdk.core.exception.SdkClientException.create("x".repeat(300))))
                .hasSize(203);
    }

    @Test
    void turnedOffWithoutABucket() {
        BlogImages off = new BlogImages(new BlogImageProperties("", null, 0, null, null), PRESIGNER);
        assertThat(off.enabled()).isFalse();
        assertThat(off.viewUrl("blogs/1/00000000-0000-0000-0000-000000000000.jpg")).isNull();
        assertThatThrownBy(() -> off.uploadLink(1L, "image/png", 10))
                .isInstanceOfSatisfying(BlogImages.ImageException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
