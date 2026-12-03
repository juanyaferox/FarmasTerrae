package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.config.AwsS3Properties;
import org.apache.commons.io.FilenameUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Service
public class S3StorageService {

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final AwsS3Properties properties;

    public S3StorageService(S3Client s3Client, S3Presigner s3Presigner, AwsS3Properties properties) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.properties = properties;
    }

    /**
     * Sube un archivo al bucket de S3 y devuelve la URL
     *
     * @param file   El archivo a subir
     * @param folder La carpeta donde se guardará (opcional)
     * @return La URL del archivo subido
     */
    public String uploadFile(MultipartFile file, String folder) {
        rejectEmptyFile(file);
        String key = buildObjectKey(folder, file.getOriginalFilename());
        putObject(key, file);
        return buildObjectUrl(key);
    }

    /**
     * Elimina un archivo de S3 a partir de su URL (o de su clave)
     *
     * @param fileUrl La URL completa del archivo a eliminar, o directamente su clave
     */
    public void deleteFile(String fileUrl) {
        String key = extractKeyFromUrl(fileUrl);
        if (key == null) {
            return;
        }
        try {
            s3Client.deleteObject(request -> request.bucket(properties.bucketName()).key(key));
        } catch (S3Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Error al eliminar de S3: " + e.getMessage(), e);
        }
    }

    /**
     * Genera una URL firmada para descargar un archivo de S3
     *
     * @param key      La clave del objeto en S3
     * @param duration La duración de validez de la URL firmada
     * @return La URL firmada
     */
    public String generatePresignedUrl(String key, Duration duration) {
        try {
            return s3Presigner.presignGetObject(presign -> presign
                            .signatureDuration(duration)
                            .getObjectRequest(get -> get.bucket(properties.bucketName()).key(key)))
                    .url()
                    .toString();
        } catch (S3Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Error al generar URL firmada: " + e.getMessage(), e);
        }
    }

    /**
     * Resolves the object key from a stored image path: a plain key, a virtual-hosted AWS URL
     * ({@code https://bucket.s3.region.amazonaws.com/key}) or a path-style URL
     * ({@code http://host/bucket/key}, as used by MinIO). URLs of another bucket are returned unchanged.
     *
     * @return the object key, or {@code null} when there is no path
     */
    public String extractKeyFromUrl(String fileUrl) {
        if (!StringUtils.hasLength(fileUrl)) {
            return null;
        }
        if (!fileUrl.startsWith("http")) {
            return fileUrl;
        }
        URI uri = parseUrl(fileUrl);
        String path = stripLeadingSlash(uri.getPath());
        if (isVirtualHostedBucketHost(uri.getHost())) {
            return path;
        }
        return keyAfterBucketSegment(path).orElse(fileUrl);
    }

    private static void rejectEmptyFile(MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo está vacío");
        }
    }

    /** Unique name (avoids collisions), optionally inside {@code folder}. */
    private static String buildObjectKey(String folder, String originalFilename) {
        String fileName = UUID.randomUUID() + "." + FilenameUtils.getExtension(originalFilename);
        if (!StringUtils.hasLength(folder)) {
            return fileName;
        }
        return folder + "/" + fileName;
    }

    private void putObject(String key, MultipartFile file) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.bucketName())
                .key(key)
                .contentType(file.getContentType())
                .build();
        try (InputStream content = file.getInputStream()) {
            s3Client.putObject(request, RequestBody.fromInputStream(content, file.getSize()));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al procesar el archivo", e);
        } catch (S3Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Error al subir a S3: " + e.getMessage(), e);
        }
    }

    /**
     * URL stored for an uploaded object: path-style on the public address of a custom endpoint
     * (MinIO), otherwise the virtual-hosted AWS S3 URL. Images are always served through presigned
     * URLs, so the bucket can stay private.
     */
    private String buildObjectUrl(String key) {
        if (properties.hasCustomEndpoint()) {
            return properties.effectivePublicEndpoint() + "/" + properties.bucketName() + "/" + key;
        }
        return "https://" + properties.bucketName() + ".s3." + properties.region() + ".amazonaws.com/" + key;
    }

    private static URI parseUrl(String fileUrl) {
        try {
            return new URI(fileUrl);
        } catch (URISyntaxException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al obtener la imagen", e);
        }
    }

    private static String stripLeadingSlash(String path) {
        if (path == null) {
            return "";
        }
        if (path.startsWith("/")) {
            return path.substring(1);
        }
        return path;
    }

    private boolean isVirtualHostedBucketHost(String host) {
        return host != null && host.startsWith(properties.bucketName() + ".s3.");
    }

    /** Path-style URLs (AWS or MinIO) put the bucket in the first path segment. */
    private Optional<String> keyAfterBucketSegment(String path) {
        String[] segments = path.split("/", 2);
        if (segments.length == 2 && segments[0].equals(properties.bucketName())) {
            return Optional.of(segments[1]);
        }
        return Optional.empty();
    }
}
