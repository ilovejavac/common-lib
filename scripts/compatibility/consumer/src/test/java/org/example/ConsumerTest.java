package org.example;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import static org.assertj.core.api.Assertions.assertThat;

class ConsumerTest {

    @Test
    void shouldUseTransitiveKotlinCoroutinesAopAspectjAndCaffeine() {
        var cache = Caffeine.newBuilder().<String, String>build();
        cache.put("value", new Consumer().value());
        var factory = new AspectJProxyFactory(new GreetingService());
        factory.addAspect(new GreetingAspect());
        GreetingService proxy = factory.getProxy();
        assertThat(proxy.greet(cache.getIfPresent("value"))).isEqualTo("advised:transitive");
        assertThat(kotlin.jvm.JvmClassMappingKt.getKotlinClass(Consumer.class).getSimpleName()).isEqualTo("Consumer");
    }

    static class GreetingService {
        public String greet(String value) { return value; }
    }

    @Aspect
    static class GreetingAspect {
        @Around("execution(* org.example.ConsumerTest.GreetingService.greet(..))")
        public Object advise(ProceedingJoinPoint invocation) throws Throwable {
            return "advised:" + invocation.proceed();
        }
    }
}
