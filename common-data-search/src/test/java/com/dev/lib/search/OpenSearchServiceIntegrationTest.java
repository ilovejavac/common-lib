package com.dev.lib.search;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.spring.boot.autoconfigure.OpenSearchClientAutoConfiguration;
import org.opensearch.spring.boot.autoconfigure.OpenSearchRestClientAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "OPENSEARCH_IT", matches = "true")
class OpenSearchServiceIntegrationTest {
    @Test
    void shouldIndexSearchAndDeleteDedicatedIndex() {
        String index = "commonlib-it-" + UUID.randomUUID();
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(OpenSearchRestClientAutoConfiguration.class,
                        OpenSearchClientAutoConfiguration.class))
                .withPropertyValues("opensearch.uris=" + System.getenv("OPENSEARCH_URL"),
                        "opensearch.username=" + System.getenv().getOrDefault("OPENSEARCH_USERNAME", ""),
                        "opensearch.password=" + System.getenv().getOrDefault("OPENSEARCH_PASSWORD", ""))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var client = context.getBean(OpenSearchClient.class);
                    client.indices().create(request -> request.index(index));
                    try {
                        client.index(request -> request.index(index).id("one").document(Map.of("name", "example"))
                                .refresh(Refresh.WaitFor));
                        var result = client.search(request -> request.index(index)
                                .query(query -> query.match(match -> match.field("name").query(value -> value.stringValue("example")))), Map.class);
                        assertThat(result.hits().hits()).singleElement()
                                .satisfies(hit -> assertThat(hit.source()).containsEntry("name", "example"));
                    } finally {
                        client.indices().delete(request -> request.index(index));
                    }
                });
    }
}
