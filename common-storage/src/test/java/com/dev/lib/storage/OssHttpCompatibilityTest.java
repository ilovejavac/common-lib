package com.dev.lib.storage;

import com.aliyun.oss.OSSClientBuilder;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class OssHttpCompatibilityTest {
    @Test
    void shouldUploadAndDownloadUsingRealOssSdkAndStableTracing() throws Exception {
        var stored = new AtomicReference<byte[]>();
        var authorization = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                exchange.getResponseHeaders().set("x-oss-request-id", "compatibility");
                exchange.getResponseHeaders().set("ETag", "\"5d41402abc4b2a76b9719d911017c592\"");
                if (exchange.getRequestMethod().equals("PUT")) {
                    stored.set(exchange.getRequestBody().readAllBytes());
                    exchange.sendResponseHeaders(200, -1);
                } else {
                    byte[] body = stored.get();
                    exchange.getResponseHeaders().set("Content-Type", "text/plain");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
        });
        server.start();
        var client = new OSSClientBuilder().build("http://127.0.0.1:" + server.getAddress().getPort(),
                "compatibility-access", "compatibility-secret");
        try {
            byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
            assertThat(client.putObject("compatibility", "hello.txt", new ByteArrayInputStream(content)).getETag())
                    .isEqualTo("5d41402abc4b2a76b9719d911017c592");
            assertThat(authorization.get()).startsWith("OSS ");
            try (var object = client.getObject("compatibility", "hello.txt")) {
                assertThat(object.getObjectContent().readAllBytes()).isEqualTo(content);
            }
        } finally {
            client.shutdown();
            server.stop(0);
        }
    }
}
