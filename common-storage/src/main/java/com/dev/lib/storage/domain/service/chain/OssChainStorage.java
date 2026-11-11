package com.dev.lib.storage.domain.service.chain;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.AppendObjectRequest;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.HttpMethod;
import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.config.condition.ConditionalOnResolvedStorageType;
import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.Storage;
import com.dev.lib.storage.domain.model.ObjectStat;
import com.dev.lib.storage.domain.model.PresignedDownload;
import com.dev.lib.storage.domain.model.PresignedUpload;
import com.dev.lib.storage.domain.model.StorageType;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.FilterInputStream;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 阿里云 OSS 链式存储服务实现
 *
 * <p>支持动态 bucket，用于链式 API 调用</p>
 */
@Slf4j
@Component
@Primary
@ConditionalOnClass(name = "com.aliyun.oss.OSS")
@ConditionalOnResolvedStorageType(StorageType.OSS)
public class OssChainStorage extends AbstractChainStorage implements ChainStorageService, InitializingBean {

    private OSS ossClient;

    private OSS presignClient;

    public OssChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository
    ) {
        super(fileProperties, fileRepository);
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        AppStorageProperties.Oss oss = fileProperties.getOss();
        ossClient = buildClient(oss.getEndpoint());
        String publicEndpoint = fileProperties.getPublicEndpoint();
        presignClient = StringUtils.hasText(publicEndpoint)
                ? buildClient(publicEndpoint)
                : ossClient;
    }

    private OSS buildClient(String endpoint) {
        AppStorageProperties.Oss oss = fileProperties.getOss();
        return new OSSClientBuilder().build(
                endpoint,
                oss.getAccessKey(),
                oss.getSecretKey()
        );
    }

    private OSS presignClient() {
        return presignClient != null ? presignClient : ossClient;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, MultipartFile file) throws IOException {
        return upload(bucketName, objectKey, file.getInputStream(), file.getContentType(), file.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, InputStream inputStream) throws IOException {
        return upload(bucketName, objectKey, inputStream, null, null);
    }

    private SysFile upload(
            String bucketName,
            String objectKey,
            InputStream inputStream,
            String contentType,
            Long size
    ) throws IOException {
        ensureBucketExists(bucketName);
        // 流式上传，不预先读取内容到内存
        ossClient.putObject(bucketName, objectKey, inputStream);

        // 注意：由于未读取文件内容，无法获取文件大小
        // 将保存记录但 size 为 null，并返回文件记录
        return saveFileRecord(bucketName, objectKey, bucketName + "/" + objectKey, size, contentType);
    }

    @Override
    public InputStream download(String bucketName, String objectKey) throws IOException {
        OSSObject ossObject = ossClient.getObject(bucketName, objectKey);
        // 包装 InputStream 以在关闭时同时关闭 OSSObject，避免资源泄漏
        return new FilterInputStream(ossObject.getObjectContent()) {
            private boolean closed = false;

            @Override
            public void close() throws IOException {
                if (!closed) {
                    closed = true;
                    super.close();
                    // 显式关闭 OSSObject 以释放 HTTP 连接
                    ossObject.close();
                }
            }
        };
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String bucketName, String objectKey) {
        ossClient.deleteObject(bucketName, objectKey);

        // 同步删除数据库记录
        deleteFileRecord(bucketName, objectKey);
    }

    @Override
    public String getPresignedUrl(String bucketName, String objectKey, int expireSeconds) {
        java.util.Date expiration = new java.util.Date(
                System.currentTimeMillis() + expireSeconds * 1000L
        );
        return presignClient().generatePresignedUrl(bucketName, objectKey, expiration).toString();
    }

    @Override
    public PresignedUpload presignUpload(
            String bucketName,
            String objectKey,
            int expireSeconds,
            String contentType
    ) {
        try {
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(
                    bucketName,
                    objectKey,
                    HttpMethod.PUT
            );
            request.setExpiration(new Date(System.currentTimeMillis() + expireSeconds * 1000L));

            Map<String, String> headers = new LinkedHashMap<>();
            if (StringUtils.hasText(contentType)) {
                request.setContentType(contentType);
                headers.put("Content-Type", contentType);
            }

            URL url = presignClient().generatePresignedUrl(request);
            return new PresignedUpload(
                    "PUT",
                    url.toString(),
                    headers,
                    Instant.now().plusSeconds(expireSeconds)
            );
        } catch (Exception e) {
            throw new RuntimeException("OSS presignUpload failed", e);
        }
    }

    @Override
    public PresignedDownload presignDownload(String bucketName, String objectKey, int expireSeconds) {
        try {
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(
                    bucketName,
                    objectKey,
                    HttpMethod.GET
            );
            request.setExpiration(new Date(System.currentTimeMillis() + expireSeconds * 1000L));

            URL url = presignClient().generatePresignedUrl(request);
            return new PresignedDownload(
                    "GET",
                    url.toString(),
                    Instant.now().plusSeconds(expireSeconds)
            );
        } catch (Exception e) {
            throw new RuntimeException("OSS presignDownload failed", e);
        }
    }

    @Override
    public ObjectStat stat(String bucketName, String objectKey) throws IOException {
        try {
            ObjectMetadata metadata = ossClient.getObjectMetadata(bucketName, objectKey);
            return new ObjectStat(
                    metadata.getContentLength(),
                    metadata.getContentType(),
                    metadata.getETag()
            );
        } catch (Exception e) {
            throw new IOException("OSS stat failed", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String copy(String bucketName, String sourceKey, String targetKey) throws IOException {
        try {
            ossClient.copyObject(bucketName, sourceKey, bucketName, targetKey);

            // 获取源文件大小并同步数据库记录，返回 bizId
            ObjectMetadata metadata = ossClient.getObjectMetadata(bucketName, sourceKey);
            return saveFileRecord(
                    bucketName,
                    targetKey,
                    bucketName + "/" + targetKey,
                    metadata.getContentLength(),
                    metadata.getContentType()
            ).getBizId();
        } catch (Exception e) {
            throw new IOException("OSS copy failed", e);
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
            // 获取文件当前位置（追加需要 position）
            long position;
            try {
                position = ossClient.getObjectMetadata(bucketName, objectKey).getContentLength();
            } catch (Exception e) {
                position = 0;
            }

            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(bytes.length);

            AppendObjectRequest appendRequest = new AppendObjectRequest(
                    bucketName, objectKey,
                    new ByteArrayInputStream(bytes), metadata
            );
            appendRequest.setPosition(position);
            ossClient.appendObject(appendRequest);

            // 更新数据库记录并返回 bizId
            return saveFileRecord(bucketName, objectKey, position + bytes.length);
        } catch (Exception e) {
            throw new IOException("OSS append failed", e);
        }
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
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(bytes.length);
        ossClient.putObject(bucketName, objectKey, new ByteArrayInputStream(bytes), metadata);

        // 同步数据库记录并返回 bizId
        return saveFileRecord(bucketName, objectKey, (long) bytes.length);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String replaceLines(String bucketName, String objectKey, Storage.LineTransformer transformer) throws IOException {
        java.nio.file.Path tempInput = java.nio.file.Files.createTempFile("oss-replace-in-", ".txt");
        java.nio.file.Path tempOutput = java.nio.file.Files.createTempFile("oss-replace-out-", ".txt");

        try {
            // 1. 下载原文件到本地临时文件
            try (InputStream is = ossClient.getObject(bucketName, objectKey).getObjectContent()) {
                java.nio.file.Files.copy(is, tempInput, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            // 2. 逐行处理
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

            // 3. 上传新文件
            long fileSize = java.nio.file.Files.size(tempOutput);
            try (InputStream is = java.nio.file.Files.newInputStream(tempOutput)) {
                ossClient.putObject(bucketName, objectKey, is);
            }

            // 更新数据库记录并返回 bizId
            return saveFileRecord(bucketName, objectKey, fileSize);
        } catch (Exception e) {
            throw new IOException("OSS replaceLines failed", e);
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

    private void ensureBucketExists(String bucketName) {
        if (!ossClient.doesBucketExist(bucketName)) {
            ossClient.createBucket(bucketName);
            log.info("Created bucket: {}", bucketName);
        }
    }

    @PreDestroy
    public void destroy() {
        if (presignClient != null && presignClient != ossClient) {
            presignClient.shutdown();
        }
        if (ossClient != null) {
            ossClient.shutdown();
        }
    }
}
