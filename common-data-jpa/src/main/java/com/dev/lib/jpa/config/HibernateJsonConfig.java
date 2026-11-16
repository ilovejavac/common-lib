package com.dev.lib.jpa.config;

import com.dev.lib.config.JacksonSupport;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HibernateJsonConfig {

    @Bean
    public HibernatePropertiesCustomizer hibernatePropertiesCustomizer() {

        return properties -> properties.put(
                "hibernate.type.json_format_mapper",
                new Jackson3JsonFormatMapper(JacksonSupport.persistenceMapper())
        );
    }
}
