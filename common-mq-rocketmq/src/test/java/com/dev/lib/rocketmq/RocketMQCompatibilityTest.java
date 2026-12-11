package com.dev.lib.rocketmq;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.spring.support.RocketMQMessageConverter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.util.MimeTypeUtils;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RocketMQCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration.class,
                    RocketMQAutoConfiguration.class));

    @Test
    void shouldStartWithMessagingDisabled() {
        runner.withPropertyValues("rocketmq.name-server=false").run(context ->
                assertThat(context).hasNotFailed().doesNotHaveBean(MQTemplateInitializer.class));
    }

    @Test
    void shouldCreateTemplateAndRoundTripMessageWithConfiguredProducer() {
        runner.withPropertyValues("rocketmq.name-server=127.0.0.1:9876", "rocketmq.producer.group=compatibility")
                .withBean("defaultMQProducer", DefaultMQProducer.class, () -> mock(DefaultMQProducer.class))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(MQTemplateInitializer.class)
                            .hasSingleBean(org.apache.rocketmq.spring.core.RocketMQTemplate.class);
                    var converter = context.getBean(RocketMQMessageConverter.class).getMessageConverter();
                    var payload = new Payload("example", LocalDateTime.of(2026, 12, 2, 12, 0));
                    var message = converter.toMessage(payload,
                            new MessageHeaders(Map.of(MessageHeaders.CONTENT_TYPE, MimeTypeUtils.APPLICATION_JSON)));
                    assertThat(message).isNotNull();
                    assertThat(converter.fromMessage(MessageBuilder.fromMessage(message).build(), Payload.class))
                            .isEqualTo(payload);
                });
    }

    record Payload(String name, LocalDateTime created) { }
}
