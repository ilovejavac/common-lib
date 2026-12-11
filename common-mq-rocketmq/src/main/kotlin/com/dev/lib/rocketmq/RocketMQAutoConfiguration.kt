package com.dev.lib.rocketmq

import com.dev.lib.mq.MQ
import org.apache.rocketmq.spring.core.RocketMQTemplate as SpringRocketMQTemplate
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.context.annotation.Bean

@AutoConfiguration(after = [org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration::class])
class RocketMQAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(SpringRocketMQTemplate::class)
    fun mqTemplateInitializer(
        template: SpringRocketMQTemplate
    ): MQTemplateInitializer {
        return MQTemplateInitializer(template)
    }
}

class MQTemplateInitializer(
    template: SpringRocketMQTemplate
) {
    init {
        MQ.init(RocketMQTemplate(template))
    }
}
