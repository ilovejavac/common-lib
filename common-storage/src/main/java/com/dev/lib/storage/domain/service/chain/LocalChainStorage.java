package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.Storage;
import com.dev.lib.storage.config.condition.ConditionalOnResolvedStorageType;
import com.dev.lib.storage.domain.model.StorageType;
import com.dev.lib.storage.domain.model.ObjectStat;
import com.dev.lib.storage.domain.model.PresignedDownload;
import com.dev.lib.storage.domain.model.PresignedUpload;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * 本地文件系统链式存储服务实现
 *
 * <p>支持动态 bucket（作为根路径前缀），用于链式 API 调用</p>
 */
@Slf4j
@Component
@Primary
@ConditionalOnResolvedStorageType(StorageType.LOCAL)
public class LocalChainStorage extends AbstractChainStorage implements ChainStorageService, InitializingBean {

    private String basePath;

    public LocalChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository
    ) {
        super(fileProperties, fileRepository);
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        this.basePath = fileProperties.getLocal().getPath();
        if (basePath == null || basePath.isBlank()) {
            throw new IllegalStateException("app.storage.local.path must be configured when storage type is 'local'");
        }
        Files.createDirectories(Path.of(basePath));
    }

    private Path resolvePath(String bucketName, String objectKey) {
        // bucketName 作为子目录
        Path bucketPath = Path.of(basePath, bucketName);
        return bucketPath.resolve(objectKey);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, MultipartFile file) throws IOException {
        Path targetPath = resolvePath(bucketName, objectKey);
        // 确保父目录存在
        Files.createDirectories(targetPath.getParent());
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);

        // 同步数据库记录并返回文件记录
        return saveFileRecord(
                bucketName,
                objectKey,
                targetPath.toString(),
                file.getSize(),
                file.getContentType()
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysFile upload(String bucketName, String objectKey, InputStream inputStream) throws IOException {
        Path targetPath = resolvePath(bucketName, objectKey);
        // 确保父目录存在
        Files.createDirectories(targetPath.getParent());
        long size = Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);

        // 同步数据库记录并返回文件记录
        return saveFileRecord(bucketName, objectKey, targetPath.toString(), size);
    }

    @Override
    public InputStream download(String bucketName, String objectKey) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        return Files.newInputStream(filePath);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String bucketName, String objectKey) {
        try {
            Path filePath = resolvePath(bucketName, objectKey);
            Files.deleteIfExists(filePath);

            // 同步删除数据库记录
            deleteFileRecord(bucketName, objectKey);
        } catch (IOException e) {
            throw new RuntimeException("Local delete failed", e);
        }
    }

    @Override
    public String getPresignedUrl(String bucketName, String objectKey, int expireSeconds) {
        // 本地存储返回文件路径或 URL 前缀
        String urlPrefix = fileProperties.getLocal().getUrlPrefix();
        if (urlPrefix != null && !urlPrefix.isBlank()) {
            return urlPrefix + "/" + bucketName + "/" + objectKey;
        }
        return "file://" + resolvePath(bucketName, objectKey).toAbsolutePath();
    }

    @Override
    public PresignedUpload presignUpload(
            String bucketName,
            String objectKey,
            int expireSeconds,
            String contentType
    ) {
        throw new UnsupportedOperationException("Local storage does not support direct upload");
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
        Path filePath = resolvePath(bucketName, objectKey);
        if (!Files.exists(filePath)) {
            throw new IOException("Local object not found: " + filePath);
        }
        return new ObjectStat(Files.size(filePath), Files.probeContentType(filePath), null);
    }

    @Override
    protected String storagePath(String bucketName, String objectKey) {
        return resolvePath(bucketName, objectKey).toString();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String copy(String bucketName, String sourceKey, String targetKey) throws IOException {
        Path sourcePath = resolvePath(bucketName, sourceKey);
        Path targetPath = resolvePath(bucketName, targetKey);
        Files.createDirectories(targetPath.getParent());
        long size = Files.size(sourcePath);
        Files.copy(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);

        // 同步数据库记录并返回 bizId
        return saveFileRecord(
                bucketName,
                targetKey,
                targetPath.toString(),
                size,
                Files.probeContentType(sourcePath)
        ).getBizId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String append(String bucketName, String objectKey, String content) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        Files.createDirectories(filePath.getParent());
        Files.writeString(filePath, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        // 更新数据库记录并返回 bizId
        long newSize = Files.size(filePath);
        return updateFileRecord(bucketName, objectKey, filePath.toString(), newSize);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String appendBytes(String bucketName, String objectKey, byte[] bytes) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        Files.createDirectories(filePath.getParent());
        Files.write(filePath, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        // 更新数据库记录并返回 bizId
        long newSize = Files.size(filePath);
        return updateFileRecord(bucketName, objectKey, filePath.toString(), newSize);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String write(String bucketName, String objectKey, String content) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        Files.createDirectories(filePath.getParent());
        Files.writeString(filePath, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        // 同步数据库记录并返回 bizId
        return saveFileRecord(bucketName, objectKey, filePath.toString(),
                (long) content.getBytes(StandardCharsets.UTF_8).length).getBizId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String writeBytes(String bucketName, String objectKey, byte[] bytes) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        Files.createDirectories(filePath.getParent());
        Files.write(filePath, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        // 同步数据库记录并返回 bizId
        return saveFileRecord(bucketName, objectKey, filePath.toString(), (long) bytes.length).getBizId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String replaceLines(String bucketName, String objectKey, Storage.LineTransformer transformer) throws IOException {
        Path filePath = resolvePath(bucketName, objectKey);
        Path tempPath = Files.createTempFile("local-replace-", ".txt");

        try {
            // 1. 逐行处理
            try (BufferedReader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8);
                 BufferedWriter writer = Files.newBufferedWriter(tempPath, StandardCharsets.UTF_8)) {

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

            // 2. 替换原文件
            Files.createDirectories(filePath.getParent());
            Files.move(tempPath, filePath, StandardCopyOption.REPLACE_EXISTING);

            // 更新数据库记录并返回 bizId
            long newSize = Files.size(filePath);
            return updateFileRecord(bucketName, objectKey, filePath.toString(), newSize);
        } catch (Exception e) {
            throw new IOException("Local replaceLines failed", e);
        } finally {
            try {
                Files.deleteIfExists(tempPath);
            } catch (Exception ignored) {
            }
        }
    }
}
