package com.dev.lib.grpc;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.grpc.server.autoconfigure.GrpcServerExecutorProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.VirtualThreadTaskExecutor;

@AutoConfiguration
@ConditionalOnBooleanProperty("spring.threads.virtual.enabled")
public class GrpcExecutionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(GrpcServerExecutorProvider.class)
    GrpcServerExecutorProvider grpcServerExecutorProvider() {
        var executor = new VirtualThreadTaskExecutor("grpc-request-");
        return () -> executor;
    }
}
