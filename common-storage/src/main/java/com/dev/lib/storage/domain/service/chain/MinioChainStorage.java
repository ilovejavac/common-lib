package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.config.condition.ConditionalOnResolvedStorageType;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.StorageType;
import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * MinIO chain storage implementation.
 */
@Component
@Primary
@ConditionalOnClass(name = "io.minio.MinioClient")
@ConditionalOnResolvedStorageType(StorageType.MINIO)
public class MinioChainStorage extends AbstractS3ChainStorage {

    public MinioChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository
    ) {
        super(fileProperties, fileRepository, "MinIO");
    }

    @Override
    protected String configuredEndpoint() {
        return fileProperties.getMinio().getEndpoint();
    }

    @Override
    protected MinioClient createClient(String endpoint) {
        AppStorageProperties.Minio minio = fileProperties.getMinio();
        return MinioClient.builder()
                .endpoint(endpoint)
                .credentials(minio.getAccessKey(), minio.getSecretKey())
                .build();
    }
}
