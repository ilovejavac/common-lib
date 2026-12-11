package com.dev.lib.cache;

import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CacheApiCompatibilityTest {
    @Test
    void shouldSetReadAndDeleteUsingRedisson48BucketApi() {
        var client = mock(RedissonClient.class);
        RBucket<Object> bucket = mock(RBucket.class);
        when(client.getBucket("compatibility:42")).thenReturn(bucket);
        new RedisCache(client).afterPropertiesSet();
        var key = RedisCache.key("compatibility", 42).ttl(Duration.ofSeconds(30));
        key.set("value");
        verify(bucket).set("value", Duration.ofSeconds(30));
        when(bucket.get()).thenReturn("value");
        assertThat(key.get().value()).isEqualTo("value");
        key.set(null);
        verify(bucket).set("__NULL__", Duration.ofHours(5));
        when(bucket.delete()).thenReturn(true);
        assertThat(key.delete()).isTrue();
    }

    @Test
    void shouldReleaseOwnedLocksAndReportAcquisitionFailure() throws Exception {
        var client = mock(RedissonClient.class);
        var lock = mock(RLock.class);
        when(client.getLock("lock:compatibility")).thenReturn(lock);
        when(lock.tryLock(3, 30, TimeUnit.SECONDS)).thenReturn(true, false);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        new RedisDistributedLock(client).afterPropertiesSet();
        assertThat(RedisDistributedLock.lock("compatibility").execute(() -> "result")).isEqualTo("result");
        verify(lock).unlock();
        assertThatThrownBy(() -> RedisDistributedLock.lock("compatibility").execute(() -> "unreachable"))
                .isInstanceOf(RedisDistributedLock.LockAcquisitionException.class);
    }
}
