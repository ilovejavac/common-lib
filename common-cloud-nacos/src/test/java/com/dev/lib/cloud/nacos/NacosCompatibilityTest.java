package com.dev.lib.cloud.nacos;

import com.alibaba.cloud.nacos.NacosConfigSpringCloudAutoConfiguration;
import com.alibaba.cloud.nacos.NacosServiceManager;
import com.alibaba.cloud.nacos.discovery.NacosDiscoveryAutoConfiguration;
import com.alibaba.cloud.nacos.discovery.NacosDiscoveryClientConfiguration;
import com.alibaba.cloud.nacos.discovery.NacosServiceDiscovery;
import com.alibaba.nacos.api.naming.NamingService;
import com.alibaba.nacos.api.naming.pojo.Instance;
import org.apache.dubbo.spring.boot.autoconfigure.DubboAutoConfiguration;
import org.apache.dubbo.spring.boot.autoconfigure.DubboRelaxedBindingAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.commons.util.UtilAutoConfiguration;
import org.springframework.cloud.configuration.CompatibilityVerifierAutoConfiguration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NacosCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(UtilAutoConfiguration.class, CompatibilityVerifierAutoConfiguration.class,
                    com.alibaba.cloud.nacos.util.UtilIPv6AutoConfiguration.class,
                    NacosDiscoveryAutoConfiguration.class, NacosDiscoveryClientConfiguration.class,
                    NacosConfigSpringCloudAutoConfiguration.class, DubboRelaxedBindingAutoConfiguration.class,
                    DubboAutoConfiguration.class))
            .withPropertyValues("spring.application.name=compatibility", "spring.cloud.nacos.discovery.server-addr=127.0.0.1:1",
                    "spring.cloud.nacos.discovery.register-enabled=false", "dubbo.application.name=compatibility",
                    "dubbo.registry.address=N/A", "dubbo.application.qos-enable=false");

    @Test
    void shouldDiscoverInstancesWithCloud2026AndDubboEnabled() throws Exception {
        var naming = mock(NamingService.class);
        var manager = mock(NacosServiceManager.class);
        when(manager.getNamingService()).thenReturn(naming);
        var instance = new Instance();
        instance.setIp("127.0.0.1");
        instance.setPort(8080);
        instance.setHealthy(true);
        when(naming.selectInstances(anyString(), anyString(), anyBoolean())).thenReturn(List.of(instance));
        runner.withBean(NacosServiceManager.class, () -> manager).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(NacosServiceDiscovery.class)
                    .hasSingleBean(DubboAutoConfiguration.class)
                    .hasBean("nacosConfigSpringCloudRefreshEventListener");
            assertThat(context.getBean(DiscoveryClient.class).getInstances("orders"))
                    .singleElement().satisfies(service -> assertThat(service.getPort()).isEqualTo(8080));
        });
    }

    @Test
    void shouldDisableDiscoveryConfigAndDubbo() {
        runner.withPropertyValues("spring.cloud.nacos.discovery.enabled=false", "spring.cloud.nacos.config.enabled=false",
                "dubbo.enabled=false").run(context -> assertThat(context).hasNotFailed()
                .doesNotHaveBean(NacosServiceDiscovery.class).doesNotHaveBean(DubboAutoConfiguration.class)
                .doesNotHaveBean("nacosConfigSpringCloudRefreshEventListener"));
    }
}
