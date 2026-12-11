package com.dev.lib.search;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.spring.boot.autoconfigure.OpenSearchClientAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.OpenSearchRestClientAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.OpenSearchRestHighLevelClientAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.ReactiveOpenSearchClientAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.data.OpenSearchDataAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.data.ReactiveOpenSearchRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.convert.ElasticsearchConverter;
import org.springframework.data.elasticsearch.core.document.Document;
import org.springframework.data.annotation.Id;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class OpenSearchAutoConfigurationCompatibilityTest {

    @Test
    void shouldSerializeAndExecuteSearchThroughConfiguredSdkTransport() throws Exception {
        var received = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/compatibility/_search", exchange -> {
            try (exchange) {
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = """
                        {"took":1,"timed_out":false,"_shards":{"total":1,"successful":1,"failed":0},
                         "hits":{"total":{"value":1,"relation":"eq"},"max_score":1,
                         "hits":[{"_index":"compatibility","_id":"id-1","_score":1,
                                  "_source":{"id":"id-1","title":"example"}}]}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(OpenSearchRestClientAutoConfiguration.class,
                            OpenSearchClientAutoConfiguration.class, OpenSearchDataAutoConfiguration.class))
                    .withPropertyValues("opensearch.uris=http://127.0.0.1:" + server.getAddress().getPort())
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var response = context.getBean(OpenSearchClient.class).search(request -> request.index("compatibility")
                                .query(query -> query.match(match -> match.field("title").query(value -> value.stringValue("example")))), Map.class);
                        assertThat(response.hits().hits()).singleElement()
                                .satisfies(hit -> assertThat(hit.source()).containsEntry("title", "example"));
                        assertThat(received.get()).contains("match", "title", "example");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldAssembleFullClientAndDataMappingWithoutConnecting() {
        new ApplicationContextRunner()
                .withUserConfiguration(ScanPackage.class)
                .withPropertyValues("opensearch.uris=http://127.0.0.1:1", "app.opensearch.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(OpenSearchClient.class)
                            .hasSingleBean(ElasticsearchOperations.class)
                            .hasSingleBean(org.opensearch.data.client.osc.ReactiveOpenSearchClient.class)
                            .hasSingleBean(org.springframework.data.elasticsearch.core.ReactiveElasticsearchOperations.class)
                            .doesNotHaveBean(OpenSearchRestHighLevelClientAutoConfiguration.class);
                    var converter = context.getBean(ElasticsearchConverter.class);
                    Document document = Document.create();
                    converter.write(new SearchRecord("id-1", "example"), document);
                    assertThat(document.get("title")).isEqualTo("example");
                    assertThat(converter.read(SearchRecord.class, document)).isEqualTo(new SearchRecord("id-1", "example"));
                });
    }

    @org.springframework.data.elasticsearch.annotations.Document(indexName = "compatibility")
    record SearchRecord(@Id String id, String title) { }

    @AutoConfigurationPackage(basePackages = "org.example.commonlib.search")
    @ImportAutoConfiguration({OpenSearchRestClientAutoConfiguration.class, OpenSearchClientAutoConfiguration.class,
            OpenSearchDataAutoConfiguration.class, OpenSearchRestHighLevelClientAutoConfiguration.class,
            ReactiveOpenSearchClientAutoConfiguration.class, ReactiveOpenSearchRepositoriesAutoConfiguration.class,
            OpenSearchConfig.class})
    static class ScanPackage { }
}
