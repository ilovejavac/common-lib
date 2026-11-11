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
 * RustFS chain storage implementation.
 */
@Component
@Primary
@ConditionalOnClass(name = "io.minio.MinioClient")
@ConditionalOnResolvedStorageType(StorageType.RUSTFS)
public class RustfsChainStorage extends AbstractS3ChainStorage {

    private static final String DEFAULT_REGION = "cn-shanghai";

    public RustfsChainStorage(
            AppStorageProperties fileProperties,
            SysFileObjectRepository fileRepository
    ) {
        super(fileProperties, fileRepository, "RustFS");
    }

    @Override
    protected String configuredEndpoint() {
        return fileProperties.getRustfs().getEndpoint();
    }

    @Override
    protected MinioClient createClient(String endpoint) {
        AppStorageProperties.Rustfs rustfs = fileProperties.getRustfs();
        String region = StringUtils.hasText(rustfs.getRegion()) ? rustfs.getRegion() : DEFAULT_REGION;
        return MinioClient.builder()
                .endpoint(endpoint)
                .credentials(rustfs.getAccessKey(), rustfs.getSecretKey())
                .region(region)
                .build();
    }
}
