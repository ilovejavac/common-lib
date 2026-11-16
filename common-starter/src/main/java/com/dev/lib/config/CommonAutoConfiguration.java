package com.dev.lib.config;

import com.dev.lib.config.properties.LogstashProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

@AutoConfiguration
@ComponentScan(
        basePackages = "com.dev.lib",
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = I18nConfig.class)
)
public class CommonAutoConfiguration {

    @Bean
    @ConfigurationProperties(prefix = "app.logstash")
    public LogstashProperties logstashProperties() {

        return new LogstashProperties();
    }

}
