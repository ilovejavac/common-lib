package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.config.condition.ConditionalOnResolvedStorageType;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.StorageType;
import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Generic S3-compatible chain storage implementation.
 */
@Component
@Primary
@ConditionalOnClass(name = "io.minio.MinioClient")
@ConditionalOnResolvedStorageType(StorageType.S3)
public class S3ChainStorage extends AbstractS3ChainStorage {

    private static final String DEFAULT_REGION = "us-east-1";

    public S3ChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository
    ) {
        super(fileProperties, fileRepository, "S3");
    }

    @Override
    protected String configuredEndpoint() {
        return fileProperties.getS3().getEndpoint();
    }

    @Override
    protected MinioClient createClient(String endpoint) {
        AppStorageProperties.S3 s3 = fileProperties.getS3();
        String region = StringUtils.hasText(s3.getRegion()) ? s3.getRegion() : DEFAULT_REGION;
        MinioClient client = MinioClient.builder()
                .endpoint(endpoint)
                .credentials(s3.getAccessKey(), s3.getSecretKey())
                .region(region)
                .build();
        if (Boolean.TRUE.equals(s3.getVirtualStyle())) {
            client.enableVirtualStyleEndpoint();
        } else {
            client.disableVirtualStyleEndpoint();
        }
        return client;
    }
}
