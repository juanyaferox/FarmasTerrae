package com.iyg16260.farmasterrae.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.regions.Region;

import java.util.Objects;

/**
 * S3 settings bound from the {@code aws.*} properties.
 * <ul>
 *     <li>{@code aws.region}, {@code aws.accessKey}, {@code aws.secretKey}</li>
 *     <li>{@code aws.s3.bucket-name}, {@code aws.s3.endpoint}, {@code aws.s3.public-endpoint},
 *     {@code aws.s3.static-credentials}</li>
 * </ul>
 * Missing values default to empty strings, so callers never deal with {@code null}.
 */
@ConfigurationProperties(prefix = "aws")
public record AwsS3Properties(String region, String accessKey, String secretKey, S3 s3) {

    public AwsS3Properties {
        region = trimToEmpty(region);
        accessKey = Objects.requireNonNullElse(accessKey, "");
        secretKey = Objects.requireNonNullElse(secretKey, "");
        s3 = Objects.requireNonNullElseGet(s3, S3::empty);
    }

    public Region regionObject() {
        return Region.of(region);
    }

    public String bucketName() {
        return s3.bucketName();
    }

    public String endpoint() {
        return s3.endpoint();
    }

    public String effectivePublicEndpoint() {
        return s3.effectivePublicEndpoint();
    }

    public boolean hasCustomEndpoint() {
        return s3.hasCustomEndpoint();
    }

    public boolean staticCredentials() {
        return s3.staticCredentials();
    }

    /**
     * @param bucketName        bucket that stores the uploaded objects
     * @param endpoint          S3-compatible server reached by the application (e.g. MinIO); empty for AWS S3
     * @param publicEndpoint    browser-facing address of {@code endpoint}; defaults to {@code endpoint}
     * @param staticCredentials {@code true} to sign with {@code aws.accessKey}/{@code aws.secretKey}
     *                          instead of the AWS default credentials chain
     */
    public record S3(String bucketName, String endpoint, String publicEndpoint, boolean staticCredentials) {

        public S3 {
            bucketName = trimToEmpty(bucketName);
            endpoint = trimEndpoint(endpoint);
            publicEndpoint = trimEndpoint(publicEndpoint);
        }

        static S3 empty() {
            return new S3(null, null, null, false);
        }

        public boolean hasCustomEndpoint() {
            return !endpoint.isEmpty();
        }

        public String effectivePublicEndpoint() {
            if (publicEndpoint.isEmpty()) {
                return endpoint;
            }
            return publicEndpoint;
        }

        private static String trimEndpoint(String value) {
            return StringUtils.trimTrailingCharacter(trimToEmpty(value), '/');
        }
    }

    private static String trimToEmpty(String value) {
        if (value == null) {
            return "";
        }
        return value.trim();
    }
}
