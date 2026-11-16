package com.dev.lib.web;

import com.dev.lib.i18n.HeaderLocaleResolver;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(
        classes = MessageLocalizationTest.Application.class,
        properties = "spring.application.name=message-localization-test"
)
class MessageLocalizationTest {

    private static Locale originalLocale;

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeAll
    static void useEnglishServerLocale() {

        originalLocale = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @AfterAll
    static void restoreServerLocale() {

        Locale.setDefault(originalLocale);
        LocaleContextHolder.resetLocaleContext();
    }

    @BeforeEach
    void setUp() {

        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void shouldRegisterResolverUnderMvcRequiredBeanName() {

        assertThat(context.getBean(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME))
                .isInstanceOf(HeaderLocaleResolver.class);
    }

    @ParameterizedTest
    @MethodSource("languages")
    void shouldTranslateMissingApiErrorsIndependentlyOfServerLocale(String language, String expectedError) throws Exception {

        MockHttpServletRequestBuilder request = post("/api/documents/missing-route");
        if (language != null) {
            request.header(HttpHeaders.ACCEPT_LANGUAGE, language);
        }

        mockMvc.perform(request)
                .andExpect(jsonPath("$.message").value("request failed"))
                .andExpect(jsonPath("$.error").value(expectedError));
    }

    @Test
    void shouldUseChineseFallbackOutsideWebRequests() {

        assertThat(MessageUtils.get("error.api.not.found")).isEqualTo("接口不存在");
        assertThat(MessageUtils.get("error.unknown.key")).isEqualTo("error.unknown.key");
    }

    static Stream<Arguments> languages() {

        return Stream.of(
                Arguments.of(null, "接口不存在"),
                Arguments.of("", "接口不存在"),
                Arguments.of("zh-CN", "接口不存在"),
                Arguments.of("zh", "接口不存在"),
                Arguments.of("zh-TW", "接口不存在"),
                Arguments.of("en-US", "API not found"),
                Arguments.of("en", "API not found"),
                Arguments.of("en-GB", "API not found"),
                Arguments.of("en-US,en;q=0.9,zh-CN;q=0.8", "API not found"),
                Arguments.of("en-US;q=0.5,zh-CN;q=0.9", "接口不存在"),
                Arguments.of("en;q=0,zh-CN;q=0.8", "接口不存在"),
                Arguments.of("fr-FR", "接口不存在"),
                Arguments.of("*", "接口不存在"),
                Arguments.of("invalid_@@", "接口不存在")
        );
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class Application {
    }
}
