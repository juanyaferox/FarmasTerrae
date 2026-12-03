package com.iyg16260.farmasterrae.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

/**
 * S3 clients for AWS S3 (default) or an S3-compatible server such as MinIO ({@code aws.s3.endpoint}).
 * <ul>
 *     <li>{@code aws.s3.static-credentials=true} uses {@code aws.accessKey}/{@code aws.secretKey};
 *     otherwise the AWS default credentials chain (e.g. an EC2/ECS IAM role) is used.</li>
 *     <li>{@code aws.s3.endpoint} switches to path-style requests against that server.</li>
 *     <li>{@code aws.s3.public-endpoint} is the browser-facing address used for presigned URLs
 *     (defaults to {@code aws.s3.endpoint}).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AwsS3Properties.class)
public class S3Config {

    private static final S3Configuration PATH_STYLE = S3Configuration.builder()
            .pathStyleAccessEnabled(true)
            .build();

    private final AwsS3Properties properties;

    public S3Config(AwsS3Properties properties) {
        this.properties = properties;
    }

    @Bean
    public S3Client s3Client() {
        S3ClientBuilder builder = S3Client.builder()
                .region(properties.regionObject())
                .credentialsProvider(credentialsProvider());
        if (properties.hasCustomEndpoint()) {
            // S3-compatible server (MinIO): path-style URLs, and only the checksums an operation
            // requires (the SDK's default CRC checksums are not supported by every server)
            builder.endpointOverride(URI.create(properties.endpoint()))
                    .serviceConfiguration(PATH_STYLE)
                    .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                    .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
        }
        return builder.build();
    }

    @Bean
    public S3Presigner s3Presigner() {
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(properties.regionObject())
                .credentialsProvider(credentialsProvider());
        if (properties.hasCustomEndpoint()) {
            // Presigned URLs are opened by the browser, so sign them for the public address
            // (e.g. http://localhost:9000 instead of the Docker-internal http://minio:9000)
            builder.endpointOverride(URI.create(properties.effectivePublicEndpoint()))
                    .serviceConfiguration(PATH_STYLE);
        }
        return builder.build();
    }

    /**
     * Returns an independent provider for each client, so closing one client never closes the
     * provider still used by the other one.
     */
    AwsCredentialsProvider credentialsProvider() {
        if (properties.staticCredentials()) {
            return staticCredentialsProvider();
        }
        return DefaultCredentialsProvider.builder().build();
    }

    private AwsCredentialsProvider staticCredentialsProvider() {
        if (!StringUtils.hasText(properties.accessKey()) || !StringUtils.hasText(properties.secretKey())) {
            throw new IllegalStateException(
                    "aws.s3.static-credentials=true requires both aws.accessKey and aws.secretKey");
        }
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
    }
}
