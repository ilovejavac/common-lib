package com.dev.lib.storage.domain.service.chain;

import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.OSS;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.ObjectMetadata;
import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.ObjectStat;
import com.dev.lib.storage.domain.model.PresignedUpload;
import com.dev.lib.storage.domain.model.StorageType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URL;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OssChainStorageTest {

    @Test
    void presignUploadShouldUsePutAndContentType() throws Exception {

        OSS ossClient = mock(OSS.class);
        OssChainStorage storage = new OssChainStorage(
                storageProperties(),
                mock(SysFileObjectRepository.class)
        );
        ReflectionTestUtils.setField(storage, "ossClient", ossClient);
        when(ossClient.generatePresignedUrl(any(GeneratePresignedUrlRequest.class)))
                .thenReturn(new URL("https://oss.example.com/bucket/hello.txt?signature"));

        PresignedUpload upload = storage.presignUpload("bucket", "hello.txt", 60, "text/plain");

        assertThat(upload.method()).isEqualTo("PUT");
        assertThat(upload.headers()).containsEntry("Content-Type", "text/plain");

        ArgumentCaptor<GeneratePresignedUrlRequest> request =
                ArgumentCaptor.forClass(GeneratePresignedUrlRequest.class);
        verify(ossClient).generatePresignedUrl(request.capture());
        assertThat(request.getValue().getMethod()).isEqualTo(HttpMethod.PUT);
        assertThat(request.getValue().getContentType()).isEqualTo("text/plain");
        assertThat(request.getValue().getExpiration()).isNotNull();
    }

    @Test
    void statShouldReadOssMetadata() throws Exception {

        OSS ossClient = mock(OSS.class);
        OssChainStorage storage = new OssChainStorage(
                storageProperties(),
                mock(SysFileObjectRepository.class)
        );
        ReflectionTestUtils.setField(storage, "ossClient", ossClient);

        ObjectMetadata metadata = mock(ObjectMetadata.class);
        when(metadata.getContentLength()).thenReturn(9L);
        when(metadata.getContentType()).thenReturn("text/plain");
        when(metadata.getETag()).thenReturn("etag-1");
        when(ossClient.getObjectMetadata("bucket", "hello.txt")).thenReturn(metadata);

        ObjectStat stat = storage.stat("bucket", "hello.txt");

        assertThat(stat.size()).isEqualTo(9L);
        assertThat(stat.contentType()).isEqualTo("text/plain");
        assertThat(stat.etag()).isEqualTo("etag-1");
    }

    private AppStorageProperties storageProperties() {

        AppStorageProperties properties = new AppStorageProperties();
        properties.setType(StorageType.OSS);

        AppStorageProperties.Oss oss = new AppStorageProperties.Oss();
        oss.setEndpoint("https://oss-cn-shanghai.aliyuncs.com");
        oss.setAccessKey("test-access");
        oss.setSecretKey("test-secret");
        oss.setBucket("bucket");
        properties.setOss(oss);
        return properties;
    }
}
