package com.dev.lib.cache.config;

import org.aopalliance.intercept.MethodInterceptor;
import org.redisson.spring.data.connection.RedissonConnection;
import org.redisson.spring.data.connection.RedissonConnectionFactory;
import org.redisson.spring.data.connection.SpringData42JsonCommands;
import org.redisson.spring.starter.RedissonAutoConfigurationV4;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisClusterConnection;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisJsonCommands;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

@AutoConfiguration(after = RedissonAutoConfigurationV4.class)
@ConditionalOnClass({RedissonConnectionFactory.class, RedisJsonCommands.class})
public class RedissonSpringData42AutoConfiguration {

    @Bean
    static BeanPostProcessor redissonSpringData42Connections() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (!(bean instanceof RedissonConnectionFactory)) return bean;
                var factory = new ProxyFactory(bean);
                factory.setProxyTargetClass(true);
                factory.addAdvice((MethodInterceptor) invocation -> {
                    Object result = invocation.proceed();
                    if (result instanceof RedissonConnection connection) {
                        return adapt(connection);
                    }
                    return result;
                });
                return factory.getProxy();
            }
        };
    }

    private static RedisConnection adapt(RedissonConnection connection) {
        var json = new SpringData42JsonCommands(connection);
        Class<?> contract = connection instanceof RedisClusterConnection
                ? RedisClusterConnection.class : RedisConnection.class;
        return (RedisConnection) Proxy.newProxyInstance(contract.getClassLoader(), new Class<?>[]{contract},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("jsonCommands")) return json;
                    if (method.getName().equals("commands")) return proxy;
                    try {
                        return method.invoke(method.getDeclaringClass() == RedisJsonCommands.class ? json : connection,
                                arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }
}
