package com.dev.lib.cache;

import com.dev.lib.cache.config.RedissonSpringData42AutoConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.redisson.spring.starter.RedissonAutoConfigurationV4;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "REDIS_IT", matches = "true")
class RedisServiceIntegrationTest {

    @Test
    void shouldRoundTripCacheSpringDataAndLocksOnDedicatedRedis() {
        String namespace = "commonlib-it:" + UUID.randomUUID();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedissonAutoConfigurationV4.class,
                        RedissonSpringData42AutoConfiguration.class, DataRedisAutoConfiguration.class))
                .withPropertyValues("spring.data.redis.url=" + System.getenv("REDIS_URL"))
                .withBean(RedissonAutoConfigurationCustomizer.class,
                        () -> config -> config.setCodec(StringCodec.INSTANCE))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var client = context.getBean(RedissonClient.class);
                    new RedisCache(client).afterPropertiesSet();
                    var template = context.getBean(StringRedisTemplate.class);
                    try {
                        RedisCache.key(namespace).ttl(Duration.ofSeconds(30)).set("cache-value");
                        assertThat(template.opsForValue().get(namespace)).isEqualTo("cache-value");
                        template.opsForValue().set(namespace, "spring-value", Duration.ofSeconds(30));
                        assertThat(RedisCache.key(namespace).get().value()).isEqualTo("spring-value");
                        var lock = client.getLock(namespace + ":lock");
                        assertThat(lock.tryLock(1, 10, TimeUnit.SECONDS)).isTrue();
                        try {
                            assertThat(lock.isHeldByCurrentThread()).isTrue();
                        } finally {
                            lock.unlock();
                        }
                    } finally {
                        client.getKeys().delete(namespace, namespace + ":lock");
                    }
                });
    }
}
