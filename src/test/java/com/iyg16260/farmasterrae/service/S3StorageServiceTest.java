package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.config.AwsS3Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3StorageServiceTest {

    private static final String BUCKET = "farmasterrae";
    private static final String FOLDER = "product-images";
    private static final String KEY = FOLDER + "/photo.jpg";
    private static final String UUID_JPG = "[0-9a-f-]{36}\\.jpg";
    private static final byte[] CONTENT = {1, 2, 3};

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Presigner s3Presigner;

    @Test
    void uploadsToAwsAndReturnsTheVirtualHostedUrl() {
        String url = awsService().uploadFile(image(), FOLDER);

        assertThat(url).matches("https://farmasterrae\\.s3\\.eu-west-1\\.amazonaws\\.com/product-images/" + UUID_JPG);
        PutObjectRequest request = capturePutRequest();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.key()).isEqualTo(url.substring(url.indexOf(FOLDER)));
        assertThat(request.contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void uploadsToMinioAndReturnsThePublicEndpointUrlWithoutTrailingSlash() {
        String url = minioService("http://localhost:9000/").uploadFile(image(), FOLDER);

        assertThat(url).matches("http://localhost:9000/farmasterrae/product-images/" + UUID_JPG);
    }

    @Test
    void uploadsToMinioAndFallsBackToTheEndpointWithoutAPublicOne() {
        String url = minioService("").uploadFile(image(), FOLDER);

        assertThat(url).matches("http://minio:9000/farmasterrae/product-images/" + UUID_JPG);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void uploadsToTheBucketRootWithoutAFolder(String folder) {
        String url = awsService().uploadFile(image(), folder);

        assertThat(url).matches("https://farmasterrae\\.s3\\.eu-west-1\\.amazonaws\\.com/" + UUID_JPG);
        assertThat(capturePutRequest().key()).matches(UUID_JPG);
    }

    @Test
    void rejectsAnEmptyFileWithBadRequest() {
        MultipartFile empty = new MockMultipartFile("image", "photo.jpg", "image/jpeg", new byte[0]);

        assertStatus(() -> awsService().uploadFile(empty, FOLDER), HttpStatus.BAD_REQUEST);
        verifyNoInteractions(s3Client);
    }

    @Test
    void reportsAnUnreadableFileAsInternalError() throws IOException {
        MultipartFile unreadable = mock(MultipartFile.class);
        when(unreadable.isEmpty()).thenReturn(false);
        when(unreadable.getOriginalFilename()).thenReturn("photo.jpg");
        when(unreadable.getInputStream()).thenThrow(new IOException("disk error"));

        assertStatus(() -> awsService().uploadFile(unreadable, FOLDER), HttpStatus.INTERNAL_SERVER_ERROR);
        verifyNoInteractions(s3Client);
    }

    @Test
    void reportsAnS3UploadFailureAsInternalError() {
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(s3Failure());

        assertStatus(() -> awsService().uploadFile(image(), FOLDER), HttpStatus.INTERNAL_SERVER_ERROR);
    }

    static Stream<Arguments> deletableLocations() {
        return Stream.of(
                Arguments.of("https://farmasterrae.s3.eu-west-1.amazonaws.com/" + KEY),
                Arguments.of("http://localhost:9000/farmasterrae/" + KEY),
                Arguments.of(KEY));
    }

    @ParameterizedTest
    @MethodSource("deletableLocations")
    void deletesTheObjectReferencedByTheStoredLocation(String location) {
        awsService().deleteFile(location);

        DeleteObjectRequest request = captureDeleteRequest();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.key()).isEqualTo(KEY);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void ignoresAMissingLocationOnDelete(String location) {
        awsService().deleteFile(location);

        verifyNoInteractions(s3Client);
    }

    @Test
    @SuppressWarnings("unchecked")
    void reportsAnS3DeleteFailureAsInternalError() {
        when(s3Client.deleteObject(any(Consumer.class))).thenThrow(s3Failure());

        assertStatus(() -> awsService().deleteFile(KEY), HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    @SuppressWarnings("unchecked")
    void generatesAPresignedUrlForTheObject() throws MalformedURLException {
        PresignedGetObjectRequest presigned = mock(PresignedGetObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://signed.example.com/" + KEY).toURL());
        when(s3Presigner.presignGetObject(any(Consumer.class))).thenReturn(presigned);

        String url = awsService().generatePresignedUrl(KEY, Duration.ofMinutes(5));

        assertThat(url).isEqualTo("https://signed.example.com/" + KEY);
        GetObjectPresignRequest request = capturePresignRequest();
        assertThat(request.signatureDuration()).isEqualTo(Duration.ofMinutes(5));
        GetObjectRequest getObject = request.getObjectRequest();
        assertThat(getObject.bucket()).isEqualTo(BUCKET);
        assertThat(getObject.key()).isEqualTo(KEY);
    }

    @Test
    @SuppressWarnings("unchecked")
    void reportsAPresignFailureAsInternalError() {
        when(s3Presigner.presignGetObject(any(Consumer.class))).thenThrow(s3Failure());

        assertStatus(() -> awsService().generatePresignedUrl(KEY, Duration.ofMinutes(5)),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    static Stream<Arguments> storedLocations() {
        String foreignUrl = "https://cdn.example.com/other-bucket/photo.jpg";
        String foreignVirtualHost = "https://other.s3.eu-west-1.amazonaws.com/photo.jpg";
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("", null),
                Arguments.of(KEY, KEY),
                Arguments.of("https://farmasterrae.s3.eu-west-1.amazonaws.com/" + KEY, KEY),
                Arguments.of("https://s3.amazonaws.com/farmasterrae/" + KEY, KEY),
                Arguments.of("https://s3.eu-west-1.amazonaws.com/farmasterrae/" + KEY, KEY),
                Arguments.of("http://localhost:9000/farmasterrae/" + KEY, KEY),
                Arguments.of(foreignUrl, foreignUrl),
                Arguments.of(foreignVirtualHost, foreignVirtualHost),
                Arguments.of("http:opaque-location", "http:opaque-location"));
    }

    @ParameterizedTest
    @MethodSource("storedLocations")
    void extractsTheObjectKeyFromAStoredLocation(String location, String expectedKey) {
        assertThat(awsService().extractKeyFromUrl(location)).isEqualTo(expectedKey);
    }

    @Test
    void reportsAMalformedUrlAsInternalError() {
        assertStatus(() -> awsService().extractKeyFromUrl("http://bad host/farmasterrae/photo.jpg"),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private S3StorageService awsService() {
        return service(new AwsS3Properties.S3(BUCKET, "", "", false));
    }

    private S3StorageService minioService(String publicEndpoint) {
        return service(new AwsS3Properties.S3(BUCKET, "http://minio:9000", publicEndpoint, true));
    }

    private S3StorageService service(AwsS3Properties.S3 s3) {
        return new S3StorageService(s3Client, s3Presigner, new AwsS3Properties("eu-west-1", "", "", s3));
    }

    private static MultipartFile image() {
        return new MockMultipartFile("image", "photo.jpg", "image/jpeg", CONTENT);
    }

    private static S3Exception s3Failure() {
        return (S3Exception) S3Exception.builder().message("S3 unavailable").statusCode(503).build();
    }

    private static void assertStatus(Runnable call, HttpStatus expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(expected));
    }

    private PutObjectRequest capturePutRequest() {
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(request.capture(), any(RequestBody.class));
        return request.getValue();
    }

    @SuppressWarnings("unchecked")
    private DeleteObjectRequest captureDeleteRequest() {
        ArgumentCaptor<Consumer<DeleteObjectRequest.Builder>> customizer = ArgumentCaptor.forClass(Consumer.class);
        verify(s3Client).deleteObject(customizer.capture());
        DeleteObjectRequest.Builder builder = DeleteObjectRequest.builder();
        customizer.getValue().accept(builder);
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private GetObjectPresignRequest capturePresignRequest() {
        ArgumentCaptor<Consumer<GetObjectPresignRequest.Builder>> customizer = ArgumentCaptor.forClass(Consumer.class);
        verify(s3Presigner).presignGetObject(customizer.capture());
        GetObjectPresignRequest.Builder builder = GetObjectPresignRequest.builder();
        customizer.getValue().accept(builder);
        return builder.build();
    }
}
