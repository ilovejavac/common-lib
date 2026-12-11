package com.dev.lib.cache;

import com.dev.lib.cache.config.RedissonSpringData42AutoConfiguration;

import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.spring.data.connection.RedissonConnectionFactory;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.redisson.spring.starter.RedissonAutoConfigurationV4;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.lang.reflect.Modifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class RedissonCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RedissonAutoConfigurationV4.class, DataRedisAutoConfiguration.class,
                    RedissonSpringData42AutoConfiguration.class))
            .withPropertyValues("spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1")
            .withBean(RedissonAutoConfigurationCustomizer.class,
                    () -> config -> config.setLazyInitialization(true).setCodec(StringCodec.INSTANCE));

    @Test
    void shouldAssembleBootAutoConfigurationAndSpringDataConnections() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(RedissonClient.class)
                    .hasSingleBean(RedisConnectionFactory.class).hasSingleBean(StringRedisTemplate.class);
            var client = context.getBean(RedissonClient.class);
            assertThat(client.getConfig().getCodec()).isSameAs(StringCodec.INSTANCE);
            var factory = context.getBean(RedissonConnectionFactory.class);
            try (var connection = factory.getConnection()) {
                assertThat(connection.isClosed()).isFalse();
                assertConcreteApi(connection.getClass(), org.springframework.data.redis.connection.RedisConnection.class);
            }
            var reactive = factory.getReactiveConnection();
            assertConcreteApi(reactive.getClass(), org.springframework.data.redis.connection.ReactiveRedisConnection.class);
            reactive.close();
            assertThatThrownBy(factory::getClusterConnection).hasMessageContaining("not in Cluster mode");
            assertThat(client.getBucket("compatibility").getName()).isEqualTo("compatibility");
            assertThat(client.getLock("compatibility-lock").getName()).isEqualTo("compatibility-lock");
        });
    }

    @Test
    void shouldPreserveApplicationTemplateAndCodec() {
        var template = new StringRedisTemplate(mock(RedisConnectionFactory.class));
        RedisSerializer<String> serializer = RedisSerializer.string();
        template.setValueSerializer(serializer);
        runner.withBean("applicationStringTemplate", StringRedisTemplate.class, () -> template).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(StringRedisTemplate.class);
            assertThat(context.getBean(StringRedisTemplate.class)).isSameAs(template);
            assertThat(template.getValueSerializer()).isSameAs(serializer);
            assertThat(context.getBean(RedissonClient.class).getConfig().getCodec()).isSameAs(StringCodec.INSTANCE);
        });
    }

    @Test
    void shouldPreserveApplicationConnectionFactory() {
        var factory = mock(RedisConnectionFactory.class);
        runner.withBean("applicationConnectionFactory", RedisConnectionFactory.class, () -> factory)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(RedisConnectionFactory.class);
                    assertThat(context.getBean(RedisConnectionFactory.class)).isSameAs(factory);
                });
    }

    @Test
    void shouldBackOffWhenRedisApiIsAbsent() {
        runner.withClassLoader(new FilteredClassLoader(RedissonClient.class, org.redisson.Redisson.class))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RedissonClient.class));
    }

    private static void assertConcreteApi(Class<?> implementation, Class<?> contract) throws Exception {
        for (var method : contract.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers())) {
                assertThat(Modifier.isAbstract(implementation.getMethod(method.getName(), method.getParameterTypes())
                        .getModifiers())).as(method.toString()).isFalse();
            }
        }
    }
}
