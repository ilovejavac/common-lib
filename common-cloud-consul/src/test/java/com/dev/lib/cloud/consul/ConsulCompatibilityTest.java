package com.dev.lib.cloud.consul;

import org.apache.dubbo.spring.boot.autoconfigure.DubboAutoConfiguration;
import org.apache.dubbo.spring.boot.autoconfigure.DubboRelaxedBindingAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.commons.util.UtilAutoConfiguration;
import org.springframework.cloud.configuration.CompatibilityVerifierAutoConfiguration;
import org.springframework.cloud.consul.ConsulAutoConfiguration;
import org.springframework.cloud.consul.discovery.ConsulDiscoveryClient;
import org.springframework.cloud.consul.discovery.ConsulDiscoveryClientConfiguration;
import org.springframework.cloud.consul.discovery.ConsulDiscoveryProperties;

import static org.assertj.core.api.Assertions.assertThat;

class ConsulCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(UtilAutoConfiguration.class, CompatibilityVerifierAutoConfiguration.class,
                    ConsulAutoConfiguration.class, ConsulDiscoveryClientConfiguration.class,
                    DubboRelaxedBindingAutoConfiguration.class, DubboAutoConfiguration.class))
            .withPropertyValues("spring.application.name=compatibility", "spring.cloud.consul.port=1",
                    "spring.cloud.consul.discovery.register=false", "dubbo.application.name=compatibility",
                    "dubbo.registry.address=N/A", "dubbo.application.qos-enable=false");

    @Test
    void shouldAssembleDiscoveryWithCloud2026AndDubboEnabled() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ConsulDiscoveryClient.class)
                    .hasSingleBean(DubboAutoConfiguration.class);
            assertThat(context.getBean(ConsulDiscoveryClient.class).description()).containsIgnoringCase("consul");
            assertThat(context.getBean(ConsulDiscoveryProperties.class).isRegister()).isFalse();
        });
    }

    @Test
    void shouldDisableConsulAndDubbo() {
        runner.withPropertyValues("spring.cloud.consul.enabled=false", "dubbo.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ConsulDiscoveryClient.class)
                        .doesNotHaveBean(DubboAutoConfiguration.class));
    }
}
