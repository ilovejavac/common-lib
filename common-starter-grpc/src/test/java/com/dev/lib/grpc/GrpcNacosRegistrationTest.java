package com.dev.lib.grpc;

import com.alibaba.cloud.nacos.NacosServiceManager;
import com.alibaba.cloud.nacos.discovery.NacosDiscoveryAutoConfiguration;
import com.alibaba.cloud.nacos.registry.NacosServiceRegistryAutoConfiguration;
import com.alibaba.cloud.nacos.util.UtilIPv6AutoConfiguration;
import com.alibaba.nacos.api.naming.NamingService;
import io.grpc.BindableService;
import io.grpc.protobuf.services.HealthStatusManager;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.grpc.server.autoconfigure.GrpcServerAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.client.serviceregistry.AutoServiceRegistrationConfiguration;
import org.springframework.cloud.commons.util.UtilAutoConfiguration;
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GrpcNacosRegistrationTest {

    private final NamingService naming = mock(NamingService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SslAutoConfiguration.class, UtilAutoConfiguration.class, UtilIPv6AutoConfiguration.class,
                    NacosDiscoveryAutoConfiguration.class, AutoServiceRegistrationConfiguration.class,
                    NacosServiceRegistryAutoConfiguration.class, GrpcServerAutoConfiguration.class,
                    GrpcNacosRegistrationAutoConfiguration.class))
            .withBean(BindableService.class, () -> new HealthStatusManager().getHealthService())
            .withBean(NacosServiceManager.class, () -> {
                var manager = mock(NacosServiceManager.class);
                when(manager.getNamingService()).thenReturn(naming);
                return manager;
            })
            .withPropertyValues("spring.application.name=persistence", "spring.grpc.server.port=0",
                    "spring.cloud.nacos.discovery.ip=127.0.0.1", "spring.cloud.nacos.discovery.group=TEST",
                    "spring.cloud.nacos.discovery.cluster-name=TEST_CLUSTER", "spring.cloud.nacos.discovery.graceful-shutdown-wait-time=0");

    @Test
    void registersAndDeregistersActualGrpcPort() throws Exception {
        var boundPort = new AtomicInteger();
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            boundPort.set(context.getBean(GrpcServerLifecycle.class).getPort());
            assertThat(boundPort.get()).isPositive();
            verify(naming).registerInstance(eq("persistence"), eq("TEST"), argThat(instance ->
                    instance.getIp().equals("127.0.0.1") && instance.getPort() == boundPort.get()));
        });
        verify(naming).deregisterInstance("persistence", "TEST", "127.0.0.1", boundPort.get(), "TEST_CLUSTER");
    }

    @Test
    void preservesExplicitAdvertisedPort() {
        runner.withPropertyValues("spring.cloud.nacos.discovery.port=39091").run(context -> {
            assertThat(context).hasNotFailed();
            verify(naming).registerInstance(eq("persistence"), eq("TEST"), argThat(instance -> instance.getPort() == 39091));
        });
    }

    @Test
    void honorsDisabledRegistration() {
        runner.withPropertyValues("spring.cloud.nacos.discovery.register-enabled=false").run(context ->
                assertThat(context).hasNotFailed());
        verifyNoInteractions(naming);
    }
}
