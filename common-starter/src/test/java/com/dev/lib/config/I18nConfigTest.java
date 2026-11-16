package com.dev.lib.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class I18nConfigTest {

    @Test
    void shouldPreserveBusinessLocaleResolver() {

        new ApplicationContextRunner()
                .withUserConfiguration(BusinessConfiguration.class, I18nConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(LocaleResolver.class);
                    assertThat(context.getBean("localeResolver")).isInstanceOf(FixedLocaleResolver.class);
                });
    }

    static class BusinessConfiguration {

        @Bean
        LocaleResolver localeResolver() {

            return new FixedLocaleResolver(Locale.US);
        }
    }
}
