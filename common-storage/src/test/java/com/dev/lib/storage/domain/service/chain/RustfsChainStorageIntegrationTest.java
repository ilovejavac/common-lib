package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.PresignedDownload;
import com.dev.lib.storage.domain.model.PresignedUpload;
import com.dev.lib.storage.domain.model.StorageType;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.RemoveBucketArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.messages.Item;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "RUSTFS_IT", matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RustfsChainStorageIntegrationTest {

    private static final String ENDPOINT = System.getenv("RUSTFS_ENDPOINT");

    private static final String ACCESS_KEY = System.getenv("RUSTFS_ACCESS_KEY");

    private static final String SECRET_KEY = System.getenv("RUSTFS_SECRET_KEY");

    private static final String REGION = Optional.ofNullable(System.getenv("RUSTFS_REGION"))
            .filter(value -> !value.isBlank())
            .orElse("cn-shanghai");

    private static final String BUCKET = "commonlib-it-" + UUID.randomUUID().toString().substring(0, 8);

    private static RustfsChainStorage storage;

    private static MinioClient client;

    @BeforeAll
    static void setUp() throws Exception {

        AppStorageProperties properties = new AppStorageProperties();
        properties.setType(StorageType.RUSTFS);
        AppStorageProperties.Rustfs rustfs = new AppStorageProperties.Rustfs();
        rustfs.setEndpoint(ENDPOINT);
        rustfs.setAccessKey(ACCESS_KEY);
        rustfs.setSecretKey(SECRET_KEY);
        rustfs.setBucket(BUCKET);
        rustfs.setRegion(REGION);
        properties.setRustfs(rustfs);

        SysFileObjectRepository repository = mock(SysFileObjectRepository.class);
        when(repository.findByBucketNameAndObjectKeyForUpdate(anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(repository.save(any(SysFile.class))).thenAnswer(invocation -> {
            SysFile file = invocation.getArgument(0);
            if (file.getBizId() == null) {
                file.setBizId(UUID.randomUUID().toString());
            }
            return file;
        });

        storage = new RustfsChainStorage(
                properties,
                repository
        );
        storage.afterPropertiesSet();

        client = MinioClient.builder()
                .endpoint(ENDPOINT)
                .credentials(ACCESS_KEY, SECRET_KEY)
                .region(REGION)
                .build();
    }

    @AfterAll
    static void tearDown() throws Exception {

        if (client == null || !client.bucketExists(io.minio.BucketExistsArgs.builder().bucket(BUCKET).build())) {
            return;
        }

        for (Result<Item> result : client.listObjects(
                ListObjectsArgs.builder().bucket(BUCKET).recursive(true).build()
        )) {
            client.removeObject(RemoveObjectArgs.builder()
                    .bucket(BUCKET)
                    .object(result.get().objectName())
                    .build());
        }
        client.removeBucket(RemoveBucketArgs.builder().bucket(BUCKET).build());
    }

    @Test
    @Order(1)
    void uploadShouldCreateBucketAndPersistMetadata() throws Exception {

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "hello.txt",
                "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8)
        );

        SysFile saved = storage.upload(BUCKET, "hello.txt", file);

        assertThat(saved.getStorageType()).isEqualTo(StorageType.RUSTFS);
        assertThat(saved.getBucketName()).isEqualTo(BUCKET);
        assertThat(saved.getObjectKey()).isEqualTo("hello.txt");
        assertThat(saved.getSize()).isEqualTo(5L);
        assertThat(client.bucketExists(io.minio.BucketExistsArgs.builder().bucket(BUCKET).build())).isTrue();
        assertThat(read("hello.txt")).isEqualTo("hello");
    }

    @Test
    @Order(2)
    void writeAppendAndReplaceLinesShouldRoundTrip() throws Exception {

        storage.write(BUCKET, "notes.txt", "alpha\nbeta\n");
        storage.append(BUCKET, "notes.txt", "gamma\n");

        assertThat(read("notes.txt")).isEqualTo("alpha\nbeta\ngamma\n");

        storage.replaceLines(BUCKET, "notes.txt", (lineNum, line) -> line.toUpperCase(Locale.ROOT));

        assertThat(read("notes.txt")).isEqualTo("ALPHA\nBETA\nGAMMA\n");
    }

    @Test
    @Order(3)
    void largeAppendShouldUseMultipartCopyAndPreserveContent() throws Exception {

        byte[] original = new byte[6 * 1024 * 1024];
        Arrays.fill(original, (byte) 'A');
        storage.writeBytes(BUCKET, "large.bin", original);

        storage.appendBytes(BUCKET, "large.bin", new byte[]{'Z'});

        byte[] merged = readBytes("large.bin");
        assertThat(merged).hasSize(original.length + 1);
        assertThat(merged[original.length]).isEqualTo((byte) 'Z');
    }

    @Test
    @Order(4)
    void copyShouldCreateTargetObject() throws Exception {

        storage.copy(BUCKET, "hello.txt", "copy/hello.txt");

        assertThat(read("copy/hello.txt")).isEqualTo("hello");
    }

    @Test
    @Order(5)
    void presignedUrlShouldBeUsable() throws Exception {

        String url = storage.getPresignedUrl(BUCKET, "hello.txt", 60);

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("hello");
    }

    @Test
    @Order(6)
    void deleteShouldRemoveObject() {

        storage.delete(BUCKET, "copy/hello.txt");

        assertThatThrownBy(() -> storage.download(BUCKET, "copy/hello.txt"))
                .isInstanceOf(IOException.class);
    }

    @Test
    @Order(7)
    void presignedUploadDownloadAndCompleteShouldWork() throws Exception {

        String objectKey = "presigned/hello.txt";
        PresignedUpload upload = storage.presignUpload(BUCKET, objectKey, 60, "text/plain");

        HttpResponse<String> putResponse = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(upload.url()))
                        .header("Content-Type", upload.headers().getOrDefault("Content-Type", "application/octet-stream"))
                        .PUT(HttpRequest.BodyPublishers.ofString("presigned"))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertThat(upload.method()).isEqualTo("PUT");
        assertThat(putResponse.statusCode()).isEqualTo(200);

        SysFile completed = storage.completeUpload(BUCKET, objectKey);
        assertThat(completed.getSize()).isEqualTo(9L);
        assertThat(completed.getContentType()).contains("text/plain");

        PresignedDownload download = storage.presignDownload(BUCKET, objectKey, 60);
        HttpResponse<String> getResponse = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(download.url())).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertThat(download.method()).isEqualTo("GET");
        assertThat(getResponse.statusCode()).isEqualTo(200);
        assertThat(getResponse.body()).isEqualTo("presigned");

        storage.delete(BUCKET, objectKey);
    }

    private static String read(String objectKey) throws Exception {

        return new String(readBytes(objectKey), StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(String objectKey) throws Exception {

        try (InputStream inputStream = storage.download(BUCKET, objectKey)) {
            return inputStream.readAllBytes();
        }
    }
}
