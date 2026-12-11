package com.dev.lib.cloud.consul;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.commons.util.UtilAutoConfiguration;
import org.springframework.cloud.consul.ConsulAutoConfiguration;
import org.springframework.cloud.consul.discovery.ConsulDiscoveryClient;
import org.springframework.cloud.consul.discovery.ConsulDiscoveryClientConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "CONSUL_IT", matches = "true")
class ConsulServiceIntegrationTest {
    @Test
    void shouldReadDedicatedServiceDiscovery() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(UtilAutoConfiguration.class,
                        ConsulAutoConfiguration.class, ConsulDiscoveryClientConfiguration.class))
                .withPropertyValues("spring.cloud.consul.host=" + System.getenv("CONSUL_HOST"),
                        "spring.cloud.consul.port=" + System.getenv().getOrDefault("CONSUL_PORT", "8500"),
                        "spring.cloud.consul.discovery.acl-token=" + System.getenv().getOrDefault("CONSUL_TOKEN", ""),
                        "spring.cloud.consul.discovery.register=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(ConsulDiscoveryClient.class)
                            .getInstances(System.getenv("CONSUL_SERVICE"))).isNotEmpty();
                });
    }
}
