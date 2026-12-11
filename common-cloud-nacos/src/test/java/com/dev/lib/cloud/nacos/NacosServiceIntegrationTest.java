package com.dev.lib.cloud.nacos;

import com.alibaba.nacos.api.NacosFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "NACOS_IT", matches = "true")
class NacosServiceIntegrationTest {
    @Test
    void shouldReadDedicatedDiscoveryAndConfiguration() throws Exception {
        var properties = new Properties();
        properties.setProperty("serverAddr", System.getenv("NACOS_SERVER_ADDR"));
        properties.setProperty("namespace", System.getenv().getOrDefault("NACOS_NAMESPACE", ""));
        properties.setProperty("username", System.getenv().getOrDefault("NACOS_USERNAME", ""));
        properties.setProperty("password", System.getenv().getOrDefault("NACOS_PASSWORD", ""));
        var naming = NacosFactory.createNamingService(properties);
        var config = NacosFactory.createConfigService(properties);
        try {
            String group = System.getenv().getOrDefault("NACOS_GROUP", "DEFAULT_GROUP");
            assertThat(naming.getAllInstances(System.getenv("NACOS_SERVICE"), group)).isNotEmpty();
            assertThat(config.getConfig(System.getenv("NACOS_DATA_ID"), group, 5000)).isNotBlank();
        } finally {
            naming.shutDown();
            config.shutDown();
        }
    }
}
