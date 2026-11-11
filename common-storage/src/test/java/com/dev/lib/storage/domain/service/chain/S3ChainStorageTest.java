package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.StorageType;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class S3ChainStorageTest {

    @Test
    void defaultShouldUsePathStyle() throws Exception {

        S3ChainStorage storage = storage(false);
        storage.afterPropertiesSet();

        URI url = URI.create(storage.presignUpload("bucket", "dir/file.txt", 60, "text/plain").url());

        assertThat(url.getHost()).isEqualTo("s3.example.com");
        assertThat(url.getPath()).isEqualTo("/bucket/dir/file.txt");
    }

    @Test
    void virtualStyleShouldBeEnabledWhenConfigured() throws Exception {

        S3ChainStorage storage = storage(true);
        storage.afterPropertiesSet();

        URI url = URI.create(storage.presignUpload("bucket", "dir/file.txt", 60, "text/plain").url());

        assertThat(url.getHost()).isEqualTo("bucket.s3.example.com");
        assertThat(url.getPath()).isEqualTo("/dir/file.txt");
    }

    @Test
    void publicEndpointShouldBeUsedForPresigning() throws Exception {

        S3ChainStorage storage = storage(false, "https://public.example.com");
        storage.afterPropertiesSet();

        URI url = URI.create(storage.presignUpload("bucket", "dir/file.txt", 60, "text/plain").url());

        assertThat(url.getHost()).isEqualTo("public.example.com");
        assertThat(url.getPath()).isEqualTo("/bucket/dir/file.txt");
    }

    private S3ChainStorage storage(boolean virtualStyle) {

        return storage(virtualStyle, null);
    }

    private S3ChainStorage storage(boolean virtualStyle, String publicEndpoint) {

        AppStorageProperties properties = new AppStorageProperties();
        properties.setType(StorageType.S3);
        properties.setPublicEndpoint(publicEndpoint);
        AppStorageProperties.S3 s3 = new AppStorageProperties.S3();
        s3.setEndpoint("https://s3.example.com");
        s3.setAccessKey("test-access");
        s3.setSecretKey("test-secret");
        s3.setBucket("bucket");
        s3.setRegion("cn-shanghai");
        s3.setVirtualStyle(virtualStyle);
        properties.setS3(s3);

        return new S3ChainStorage(
                properties,
                mock(SysFileObjectRepository.class)
        );
    }
}
