package com.example.emailoutreach.template;

import com.example.emailoutreach.EmailOutreachProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.time.Duration;
import java.util.Optional;

/**
 * Template PDFs in a private S3 bucket. Credentials come from the default AWS chain: the EC2 instance's
 * IAM role on the server, the AWS CLI profile or environment variables on a laptop. Clients are created
 * on first use, so the app starts even when S3 is not set up.
 */
@Component
class S3PdfStorage implements PdfStorage {

    private final String bucket;
    private final Region region;
    private volatile S3Client client;
    private volatile S3Presigner presigner;

    S3PdfStorage(EmailOutreachProperties properties) {
        EmailOutreachProperties.Storage storage = properties.storage();
        this.bucket = storage == null ? null : storage.bucket();
        this.region = Region.of(storage == null || !StringUtils.hasText(storage.region()) ? "eu-north-1" : storage.region());
    }

    @Override
    public boolean enabled() {
        return StringUtils.hasText(bucket);
    }

    @Override
    public void put(String key, byte[] pdf) {
        call(() -> client().putObject(PutObjectRequest.builder()
                .bucket(bucket).key(key)
                .contentType("application/pdf")
                .serverSideEncryption(ServerSideEncryption.AES256)
                .build(), RequestBody.fromBytes(pdf)));
    }

    @Override
    public Optional<Long> size(String key) {
        try {
            return Optional.of(client().headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build()).contentLength());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw unavailable(e);
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    @Override
    public byte[] head(String key, int bytes) {
        return call(() -> client().getObjectAsBytes(GetObjectRequest.builder()
                .bucket(bucket).key(key).range("bytes=0-" + (bytes - 1)).build()).asByteArray());
    }

    @Override
    public byte[] get(String key) {
        return call(() -> client().getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build()).asByteArray());
    }

    @Override
    public String temporaryLink(String key, Duration validFor) {
        return call(() -> presigner().presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(validFor)
                .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build())
                .build()).url().toString());
    }

    private S3Client client() {
        if (!enabled()) {
            throw new OutreachException(HttpStatus.SERVICE_UNAVAILABLE, "PDF storage is not set up (EMAIL_OUTREACH_BUCKET)");
        }
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    client = S3Client.builder().region(region).httpClientBuilder(UrlConnectionHttpClient.builder()).build();
                }
            }
        }
        return client;
    }

    private S3Presigner presigner() {
        client(); // same checks
        if (presigner == null) {
            synchronized (this) {
                if (presigner == null) {
                    presigner = S3Presigner.builder().region(region).build();
                }
            }
        }
        return presigner;
    }

    private static <T> T call(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    private static OutreachException unavailable(Exception e) {
        return new OutreachException(HttpStatus.BAD_GATEWAY, "PDF storage error: " + e.getMessage());
    }
}
