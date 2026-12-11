package com.dev.lib.rocketmq;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "ROCKETMQ_IT", matches = "true")
class RocketMQServiceIntegrationTest {
    @Test
    void shouldResolveDedicatedTopicQueuesWithoutPublishingMessages() throws Exception {
        var producer = new DefaultMQProducer("commonlib-it-" + UUID.randomUUID());
        producer.setNamesrvAddr(System.getenv("ROCKETMQ_NAME_SERVER"));
        try {
            producer.start();
            assertThat(producer.fetchPublishMessageQueues(System.getenv("ROCKETMQ_TOPIC"))).isNotEmpty();
        } finally {
            producer.shutdown();
        }
    }
}
