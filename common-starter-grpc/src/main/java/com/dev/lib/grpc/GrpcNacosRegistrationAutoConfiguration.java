package com.dev.lib.grpc;

import com.alibaba.cloud.nacos.registry.NacosAutoServiceRegistration;
import com.alibaba.cloud.nacos.registry.NacosRegistration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.server.lifecycle.GrpcServerStartedEvent;

@AutoConfiguration(afterName = "com.alibaba.cloud.nacos.registry.NacosServiceRegistryAutoConfiguration")
@ConditionalOnClass(NacosAutoServiceRegistration.class)
@ConditionalOnBean({NacosAutoServiceRegistration.class, NacosRegistration.class})
@ConditionalOnNotWebApplication
public class GrpcNacosRegistrationAutoConfiguration {

    @Bean
    ApplicationListener<GrpcServerStartedEvent> grpcNacosRegistrationListener(
            NacosAutoServiceRegistration lifecycle, NacosRegistration registration) {
        return event -> {
            if (event.getPort() <= 0 || !registration.isRegisterEnabled() || lifecycle.isRunning()) {
                return;
            }
            if (registration.getPort() <= 0) {
                registration.setPort(event.getPort());
            }
            lifecycle.start();
        };
    }
}
