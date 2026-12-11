package com.dev.lib.storage;

import com.aliyun.oss.OSSClientBuilder;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StorageServiceIntegrationTest {

    @Test
    @EnabledIfEnvironmentVariable(named = "MINIO_IT", matches = "true")
    void shouldRoundTripDedicatedMinioBucket() throws Exception {
        String bucket = required("MINIO_BUCKET");
        String key = "commonlib-it/" + UUID.randomUUID();
        byte[] content = "common-lib-1.8.5".getBytes(StandardCharsets.UTF_8);
        try (var client = MinioClient.builder().endpoint(required("MINIO_ENDPOINT"))
                .credentials(required("MINIO_ACCESS_KEY"), required("MINIO_SECRET_KEY")).build()) {
            try {
                client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                        .stream(new ByteArrayInputStream(content), (long) content.length, null).build());
                try (var stream = client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())) {
                    assertThat(stream.readAllBytes()).isEqualTo(content);
                }
            } finally {
                client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "OSS_IT", matches = "true")
    void shouldRoundTripDedicatedOssBucket() throws Exception {
        String bucket = required("OSS_BUCKET");
        String key = "commonlib-it/" + UUID.randomUUID();
        byte[] content = "common-lib-1.8.5".getBytes(StandardCharsets.UTF_8);
        var client = new OSSClientBuilder().build(required("OSS_ENDPOINT"), required("OSS_ACCESS_KEY"), required("OSS_SECRET_KEY"));
        try {
            client.putObject(bucket, key, new ByteArrayInputStream(content));
            try (var object = client.getObject(bucket, key)) {
                assertThat(object.getObjectContent().readAllBytes()).isEqualTo(content);
            }
        } finally {
            try {
                client.deleteObject(bucket, key);
            } finally {
                client.shutdown();
            }
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value;
    }
}
