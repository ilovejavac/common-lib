package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.Storage;
import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.ObjectStat;
import com.dev.lib.storage.domain.model.PresignedDownload;
import com.dev.lib.storage.domain.model.PresignedUpload;
import io.minio.BucketExistsArgs;
import io.minio.ComposeObjectArgs;
import io.minio.SourceObject;
import io.minio.CopyObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.ObjectWriteArgs;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.Http.Method;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static java.util.Arrays.asList;

/**
 * S3-compatible chain storage base implementation.
 */
@Slf4j
public abstract class AbstractS3ChainStorage extends AbstractChainStorage
        implements ChainStorageService, InitializingBean {

    protected final String backendName;

    protected MinioClient minioClient;

    protected MinioClient presignClient;

    protected AbstractS3ChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository,
            String backendName
    ) {
        super(fileProperties, fileRepository);
        this.backendName = backendName;
    }

    protected abstract String configuredEndpoint();

    protected abstract MinioClient createClient(String endpoint) throws Exception;

    @Override
    public void afterPropertiesSet() throws Exception {
        this.minioClient = createClient(configuredEndpoint());
        String publicEndpoint = fileProperties.getPublicEndpoint();
        this.presignClient = StringUtils.hasText(publicEndpoint)
                ? createClient(publicEndpoint)
                : this.minioClient;
    }

    protected MinioClient presignClient() {
        return presignClient != null ? presignClient : minioClient;
    }

    private void ensureBucketExists(String bucketName) {
        try {
            if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build())) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("Created bucket: {}", bucketName);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to ensure bucket exists: " + bucketName, e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, MultipartFile file) throws IOException {
        ensureBucketExists(bucketName);
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .stream(file.getInputStream(), file.getSize(), null)
                            .build()
            );

            return saveFileRecord(
                    bucketName,
                    objectKey,
                    bucketName + "/" + objectKey,
                    file.getSize(),
                    file.getContentType()
            );
        } catch (Exception e) {
            throw new IOException(backendName + " upload failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, InputStream inputStream) throws IOException {
        ensureBucketExists(bucketName);
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .stream(inputStream, null, 10L * 1024 * 1024)
                            .build()
            );

            return saveFileRecord(bucketName, objectKey, bucketName + "/" + objectKey, null);
        } catch (Exception e) {
            throw new IOException(backendName + " upload failed", e);
        }
    }

    @Override
    public InputStream download(String bucketName, String objectKey) throws IOException {
        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .build()
            );
        } catch (Exception e) {
            throw new IOException(backendName + " download failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String bucketName, String objectKey) {
        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .build()
            );

            deleteFileRecord(bucketName, objectKey);
        } catch (Exception e) {
            throw new RuntimeException(backendName + " delete failed", e);
        }
    }

    @Override
    public String getPresignedUrl(String bucketName, String objectKey, int expireSeconds) {
        try {
            return presignClient().getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .method(Method.GET)
                            .expiry(expireSeconds, java.util.concurrent.TimeUnit.SECONDS)
                            .build()
            );
        } catch (Exception e) {
            throw new RuntimeException(backendName + " getPresignedUrl failed", e);
        }
    }

    @Override
    public PresignedUpload presignUpload(
            String bucketName,
            String objectKey,
            int expireSeconds,
            String contentType
    ) {
        try {
            Map<String, String> headers = new LinkedHashMap<>();
            if (StringUtils.hasText(contentType)) {
                headers.put("Content-Type", contentType);
            }

            GetPresignedObjectUrlArgs.Builder builder = GetPresignedObjectUrlArgs.builder()
                    .bucket(bucketName)
                    .object(objectKey)
                    .method(Method.PUT)
                    .expiry(expireSeconds, java.util.concurrent.TimeUnit.SECONDS);
            if (!headers.isEmpty()) {
                builder.extraHeaders(headers);
            }

            return new PresignedUpload(
                    "PUT",
                    presignClient().getPresignedObjectUrl(builder.build()),
                    headers,
                    Instant.now().plusSeconds(expireSeconds)
            );
        } catch (Exception e) {
            throw new RuntimeException(backendName + " presignUpload failed", e);
        }
    }

    @Override
    public PresignedDownload presignDownload(String bucketName, String objectKey, int expireSeconds) {

        return new PresignedDownload(
                "GET",
                getPresignedUrl(bucketName, objectKey, expireSeconds),
                Instant.now().plusSeconds(expireSeconds)
        );
    }

    @Override
    public ObjectStat stat(String bucketName, String objectKey) throws IOException {
        try {
            StatObjectResponse stat = minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .build()
            );
            return new ObjectStat(stat.size(), stat.contentType(), stat.etag());
        } catch (Exception e) {
            throw new IOException(backendName + " stat failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String copy(String bucketName, String sourceKey, String targetKey) throws IOException {
        try {
            minioClient.copyObject(
                    CopyObjectArgs.builder()
                            .bucket(bucketName)
                            .object(targetKey)
                            .source(SourceObject.builder()
                                    .bucket(bucketName)
                                    .object(sourceKey)
                                    .build())
                            .build()
            );

            StatObjectResponse stat = minioClient.statObject(
                    StatObjectArgs.builder().bucket(bucketName).object(sourceKey).build()
            );
            return saveFileRecord(
                    bucketName,
                    targetKey,
                    bucketName + "/" + targetKey,
                    stat.size(),
                    stat.contentType()
            ).getBizId();
        } catch (Exception e) {
            throw new IOException(backendName + " copy failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String append(String bucketName, String objectKey, String content) throws IOException {
        return appendBytes(bucketName, objectKey, content.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String appendBytes(String bucketName, String objectKey, byte[] bytes) throws IOException {
        ensureBucketExists(bucketName);

        try {
            boolean originalExists;
            long originalSize = 0;
            try {
                StatObjectResponse stat = minioClient.statObject(
                        StatObjectArgs.builder().bucket(bucketName).object(objectKey).build()
                );
                originalExists = true;
                originalSize = stat.size();
            } catch (Exception e) {
                originalExists = false;
            }

            if (!originalExists) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucketName)
                                .object(objectKey)
                                .stream(new ByteArrayInputStream(bytes), (long) bytes.length, null)
                                .build()
                );

                return saveFileRecord(bucketName, objectKey, (long) bytes.length);
            }

            if (originalSize <= ObjectWriteArgs.MIN_MULTIPART_SIZE) {
                return appendSmallObject(bucketName, objectKey, bytes);
            }

            String tempPath = objectKey + ".tmp." + com.dev.lib.entity.id.IDWorker.newId();
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(tempPath)
                            .stream(new ByteArrayInputStream(bytes), (long) bytes.length, null)
                            .build()
            );
            minioClient.composeObject(
                    ComposeObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .sources(asList(
                                    SourceObject.builder().bucket(bucketName).object(objectKey).build(),
                                    SourceObject.builder().bucket(bucketName).object(tempPath).build()
                            ))
                            .build()
            );
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(bucketName)
                            .object(tempPath)
                            .build()
            );

            return saveFileRecord(bucketName, objectKey, originalSize + bytes.length);
        } catch (Exception e) {
            throw new IOException(backendName + " append failed", e);
        }
    }

    private String appendSmallObject(String bucketName, String objectKey, byte[] bytes) throws Exception {

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream original = minioClient.getObject(
                GetObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectKey)
                        .build()
        )) {
            original.transferTo(output);
        }
        output.write(bytes);

        byte[] merged = output.toByteArray();
        minioClient.putObject(
                PutObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectKey)
                        .stream(new ByteArrayInputStream(merged), (long) merged.length, null)
                        .build()
        );
        return saveFileRecord(bucketName, objectKey, (long) merged.length);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String write(String bucketName, String objectKey, String content) throws IOException {
        return writeBytes(bucketName, objectKey, content.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String writeBytes(String bucketName, String objectKey, byte[] bytes) throws IOException {
        ensureBucketExists(bucketName);
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .stream(new ByteArrayInputStream(bytes), (long) bytes.length, null)
                            .build()
            );

            return saveFileRecord(bucketName, objectKey, (long) bytes.length);
        } catch (Exception e) {
            throw new IOException(backendName + " write failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String replaceLines(String bucketName, String objectKey, Storage.LineTransformer transformer) throws IOException {
        java.nio.file.Path tempInput = java.nio.file.Files.createTempFile("s3-replace-in-", ".txt");
        java.nio.file.Path tempOutput = java.nio.file.Files.createTempFile("s3-replace-out-", ".txt");

        try {
            try (InputStream is = minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectKey)
                            .build())) {
                java.nio.file.Files.copy(is, tempInput, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            try (BufferedReader reader = java.nio.file.Files.newBufferedReader(tempInput, StandardCharsets.UTF_8);
                 BufferedWriter writer = java.nio.file.Files.newBufferedWriter(tempOutput, StandardCharsets.UTF_8)) {

                String line;
                int lineNum = 0;
                while ((line = reader.readLine()) != null) {
                    lineNum++;
                    String transformed = transformer.transform(lineNum, line);
                    if (transformed != null) {
                        writer.write(transformed);
                        writer.newLine();
                    }
                }
            }

            long fileSize = java.nio.file.Files.size(tempOutput);
            try (InputStream is = java.nio.file.Files.newInputStream(tempOutput)) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucketName)
                                .object(objectKey)
                                .stream(is, fileSize, null)
                                .build()
                );
            }

            return saveFileRecord(bucketName, objectKey, fileSize);
        } catch (Exception e) {
            throw new IOException(backendName + " replaceLines failed", e);
        } finally {
            try {
                java.nio.file.Files.deleteIfExists(tempInput);
            } catch (Exception ignored) {
            }
            try {
                java.nio.file.Files.deleteIfExists(tempOutput);
            } catch (Exception ignored) {
            }
        }
    }

    @PreDestroy
    public void destroy() {
    }
}
