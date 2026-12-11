package com.dev.lib.storage.domain.service.chain;

import com.sun.net.httpserver.HttpServer;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.Http.Method;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MinioHttpCompatibilityTest {

    @Test
    void shouldUploadDownloadSignAndDecodeErrorsUsingRealSdk() throws Exception {
        var uploaded = new AtomicReference<byte[]>();
        var authorization = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/compatibility/", exchange -> {
            try (exchange) {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                if (exchange.getRequestURI().getPath().endsWith("missing.txt")) {
                    byte[] body = """
                            <Error><Code>NoSuchKey</Code><Message>Missing object</Message>
                            <Key>missing.txt</Key><BucketName>compatibility</BucketName>
                            <Resource>/compatibility/missing.txt</Resource><RequestId>test-request</RequestId></Error>
                            """.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/xml");
                    exchange.sendResponseHeaders(404, body.length);
                    exchange.getResponseBody().write(body);
                } else if (exchange.getRequestMethod().equals("PUT")) {
                    uploaded.set(exchange.getRequestBody().readAllBytes());
                    exchange.getResponseHeaders().set("ETag", "\"5d41402abc4b2a76b9719d911017c592\"");
                    exchange.sendResponseHeaders(200, -1);
                } else {
                    byte[] body = uploaded.get();
                    exchange.getResponseHeaders().set("Content-Type", "text/plain");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
        });
        server.start();
        try (var client = MinioClient.builder()
                .endpoint("http://127.0.0.1:" + server.getAddress().getPort())
                .credentials("compatibility-access", "compatibility-secret")
                .region("us-east-1").build()) {
            byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
            var result = client.putObject(PutObjectArgs.builder().bucket("compatibility").object("hello.txt")
                    .stream(new ByteArrayInputStream(content), (long) content.length, null).contentType("text/plain").build());
            assertThat(result.etag()).isEqualTo("5d41402abc4b2a76b9719d911017c592");
            assertThat(uploaded.get()).isEqualTo(content);
            assertThat(authorization.get()).startsWith("AWS4-HMAC-SHA256 ");
            try (var downloaded = client.getObject(GetObjectArgs.builder()
                    .bucket("compatibility").object("hello.txt").build())) {
                assertThat(downloaded.readAllBytes()).isEqualTo(content);
            }
            String signed = client.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .bucket("compatibility").object("hello.txt").method(Method.GET).expiry(60).build());
            assertThat(signed).contains("X-Amz-Signature=", "X-Amz-Expires=60", "X-Amz-Credential=");
            try (var http = HttpClient.newHttpClient()) {
                var response = http.send(HttpRequest.newBuilder(URI.create(signed)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).isEqualTo(content);
            }
            assertThatThrownBy(() -> client.getObject(GetObjectArgs.builder()
                    .bucket("compatibility").object("missing.txt").build()))
                    .isInstanceOfSatisfying(ErrorResponseException.class,
                            failure -> assertThat(failure.errorResponse().code()).isEqualTo("NoSuchKey"));
        } finally {
            server.stop(0);
        }
    }
}
