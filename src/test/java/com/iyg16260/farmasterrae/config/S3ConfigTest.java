package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ServiceClientConfiguration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3ConfigTest {

    private static final String BUCKET = "farmasterrae";
    private static final String KEY = "product-images/photo.jpg";
    private static final String ACCESS_KEY_ID = TestCredentials.accessKeyId();
    private static final String SIGNING_KEY = TestCredentials.secretKeyOfLength(20);

    @Test
    void awsS3UsesVirtualHostedStyleAndTheDefaultCredentialsChain() {
        S3Config config = config("eu-west-1", "", "", false, "", "");

        try (S3Client client = config.s3Client()) {
            S3ServiceClientConfiguration configuration = client.serviceClientConfiguration();

            assertThat(objectUrl(client)).isEqualTo("https://farmasterrae.s3.eu-west-1.amazonaws.com/" + KEY);
            assertThat(configuration.endpointOverride()).isEmpty();
            assertThat(configuration.credentialsProvider()).isInstanceOf(DefaultCredentialsProvider.class);
            assertThat(configuration.requestChecksumCalculation()).isEqualTo(RequestChecksumCalculation.WHEN_SUPPORTED);
            assertThat(configuration.responseChecksumValidation()).isEqualTo(ResponseChecksumValidation.WHEN_SUPPORTED);
        }
    }

    @Test
    void staticKeysAgainstAwsKeepVirtualHostedPresignedUrls() {
        S3Config config = config("eu-west-1", "", "", true, ACCESS_KEY_ID, SIGNING_KEY);

        try (S3Client client = config.s3Client(); S3Presigner presigner = config.s3Presigner()) {
            assertThat(objectUrl(client)).isEqualTo("https://farmasterrae.s3.eu-west-1.amazonaws.com/" + KEY);
            assertThat(presignedUrl(presigner))
                    .startsWith("https://farmasterrae.s3.eu-west-1.amazonaws.com/" + KEY + "?")
                    .contains("X-Amz-Credential=" + ACCESS_KEY_ID + "%2F");
        }
    }

    @Test
    void customEndpointUsesPathStyleStaticKeysAndOnlyRequiredChecksums() {
        S3Config config = config("us-east-1", "http://minio:9000", "http://localhost:9000/",
                true, ACCESS_KEY_ID, SIGNING_KEY);

        try (S3Client client = config.s3Client(); S3Presigner presigner = config.s3Presigner()) {
            S3ServiceClientConfiguration configuration = client.serviceClientConfiguration();

            assertThat(objectUrl(client)).isEqualTo("http://minio:9000/farmasterrae/" + KEY);
            assertThat(configuration.endpointOverride()).contains(URI.create("http://minio:9000"));
            assertThat(configuration.requestChecksumCalculation()).isEqualTo(RequestChecksumCalculation.WHEN_REQUIRED);
            assertThat(configuration.responseChecksumValidation()).isEqualTo(ResponseChecksumValidation.WHEN_REQUIRED);
            assertThat(configuration.credentialsProvider()).isInstanceOf(StaticCredentialsProvider.class);
            assertThat(configuration.credentialsProvider().resolveIdentity().join().accessKeyId())
                    .isEqualTo(ACCESS_KEY_ID);

            // Browsers cannot resolve the Docker-internal host, so URLs are signed for the public one
            assertThat(presignedUrl(presigner))
                    .startsWith("http://localhost:9000/farmasterrae/" + KEY + "?")
                    .contains("X-Amz-Credential=" + ACCESS_KEY_ID + "%2F");
        }
    }

    @Test
    void presignedUrlsFallBackToTheEndpointWithoutAPublicOne() {
        S3Config config = config("us-east-1", "http://localhost:9000", " ", true, ACCESS_KEY_ID, SIGNING_KEY);

        try (S3Presigner presigner = config.s3Presigner()) {
            assertThat(presignedUrl(presigner)).startsWith("http://localhost:9000/farmasterrae/" + KEY + "?");
        }
    }

    @Test
    void usesAFreshDefaultCredentialsChainUnlessStaticKeysAreEnabled() {
        S3Config config = config("us-east-1", "http://minio:9000", "", false, ACCESS_KEY_ID, SIGNING_KEY);

        AwsCredentialsProvider first = config.credentialsProvider();

        assertThat(first).isInstanceOf(DefaultCredentialsProvider.class);
        assertThat(config.credentialsProvider()).isNotSameAs(first);
    }

    static Stream<Arguments> incompleteStaticKeys() {
        return Stream.of(
                Arguments.of("", SIGNING_KEY),
                Arguments.of(" ", SIGNING_KEY),
                Arguments.of(null, SIGNING_KEY),
                Arguments.of(ACCESS_KEY_ID, ""),
                Arguments.of(ACCESS_KEY_ID, " "),
                Arguments.of(ACCESS_KEY_ID, null));
    }

    @ParameterizedTest
    @MethodSource("incompleteStaticKeys")
    void staticCredentialsRequireBothKeys(String accessKey, String signingKey) {
        S3Config config = config("us-east-1", "http://minio:9000", "", true, accessKey, signingKey);

        assertThatThrownBy(config::credentialsProvider)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("aws.accessKey")
                .hasMessageContaining("aws.secretKey");
    }

    @Test
    void bindsTheAwsPropertiesUsedByEveryProfile() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "aws.region", "eu-west-1",
                "aws.accessKey", ACCESS_KEY_ID,
                "aws.secretKey", SIGNING_KEY,
                "aws.s3.bucket-name", BUCKET,
                "aws.s3.endpoint", "http://minio:9000",
                "aws.s3.public-endpoint", "http://localhost:9000/",
                "aws.s3.static-credentials", "true"));

        AwsS3Properties properties = new Binder(source).bind("aws", AwsS3Properties.class).get();

        assertThat(properties.regionObject().id()).isEqualTo("eu-west-1");
        assertThat(properties.accessKey()).isEqualTo(ACCESS_KEY_ID);
        assertThat(properties.secretKey()).isEqualTo(SIGNING_KEY);
        assertThat(properties.bucketName()).isEqualTo(BUCKET);
        assertThat(properties.endpoint()).isEqualTo("http://minio:9000");
        assertThat(properties.effectivePublicEndpoint()).isEqualTo("http://localhost:9000");
        assertThat(properties.hasCustomEndpoint()).isTrue();
        assertThat(properties.staticCredentials()).isTrue();
    }

    @Test
    void propertiesDefaultMissingValuesToEmpty() {
        AwsS3Properties properties = new AwsS3Properties(null, null, null, null);

        assertThat(properties.region()).isEmpty();
        assertThat(properties.accessKey()).isEmpty();
        assertThat(properties.secretKey()).isEmpty();
        assertThat(properties.bucketName()).isEmpty();
        assertThat(properties.endpoint()).isEmpty();
        assertThat(properties.effectivePublicEndpoint()).isEmpty();
        assertThat(properties.hasCustomEndpoint()).isFalse();
        assertThat(properties.staticCredentials()).isFalse();
    }

    private static S3Config config(String region, String endpoint, String publicEndpoint,
                                   boolean staticCredentials, String accessKey, String signingKey) {
        AwsS3Properties.S3 s3 = new AwsS3Properties.S3(BUCKET, endpoint, publicEndpoint, staticCredentials);
        return new S3Config(new AwsS3Properties(region, accessKey, signingKey, s3));
    }

    private static String objectUrl(S3Client client) {
        return client.utilities().getUrl(request -> request.bucket(BUCKET).key(KEY)).toString();
    }

    private static String presignedUrl(S3Presigner presigner) {
        return presigner.presignGetObject(request -> request
                        .signatureDuration(Duration.ofMinutes(5))
                        .getObjectRequest(get -> get.bucket(BUCKET).key(KEY)))
                .url()
                .toString();
    }
}
