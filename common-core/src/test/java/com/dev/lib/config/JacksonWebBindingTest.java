package com.dev.lib.config;

import com.dev.lib.web.model.QueryRequest;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = JacksonWebBindingTest.Application.class)
class JacksonWebBindingTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private RequestMappingHandlerAdapter handlerAdapter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {

        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void shouldUseBootConfiguredJackson312MapperForRequestBodies() {

        JacksonJsonHttpMessageConverter converter = handlerAdapter.getMessageConverters().stream()
                .filter(JacksonJsonHttpMessageConverter.class::isInstance)
                .map(JacksonJsonHttpMessageConverter.class::cast)
                .findFirst().orElseThrow();

        assertThat(converter.getMapper()).isSameAs(mapper);
        assertThat(mapper.version().toString()).isEqualTo("3.1.2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/binding/field", "/binding/constructor", "/binding/record"})
    void shouldAcceptEmptyGenericQueryAndDefaultPagination(String endpoint) throws Exception {

        mockMvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON).content("{\"query\":{}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").isMap())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"documentName", "document_name", "document-name", "DOCUMENT_NAME", "legacy_name"})
    void shouldBindFieldAliasesAndSortThroughWebConverter(String name) throws Exception {

        mockMvc.perform(post("/binding/field").contentType(MediaType.APPLICATION_JSON).content("""
                {"query":{"%s":"report"},"order_by":[{"property":"documentName","direction":"DESC"}],"page":2,"size":10}
                """.formatted(name)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query.documentName").value("report"))
                .andExpect(jsonPath("$.orderBy[0].direction").value("DESC"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"documentName", "document_name", "document-name", "DOCUMENT_NAME", "legacy_name"})
    void shouldPreserveExplicitConstructorAliases(String name) throws Exception {

        for (String endpoint : new String[]{"/binding/constructor", "/binding/record"}) {
            mockMvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"query\":{\"" + name + "\":\"report\"}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.query.documentName").value("report"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"query\":null}", "{}", "{\"query\":{},\"page\":0}", "{\"query\":{},\"size\":1025}", "{\"query\":"})
    void shouldRejectInvalidRequestBodiesAsClientErrors(String body) throws Exception {

        mockMvc.perform(post("/binding/field").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(BindingController.class)
    static class Application {
    }

    @RestController
    static class BindingController {

        @PostMapping("/binding/field")
        QueryRequest<QueryDoc> field(@Valid @RequestBody QueryRequest<QueryDoc> request) {

            assertThat(request.getQuery()).isInstanceOf(QueryDoc.class);
            return request;
        }

        @PostMapping("/binding/constructor")
        QueryRequest<ConstructorDoc> constructor(@RequestBody QueryRequest<ConstructorDoc> request) {

            assertThat(request.getQuery()).isInstanceOf(ConstructorDoc.class);
            return request;
        }

        @PostMapping("/binding/record")
        QueryRequest<RecordDoc> record(@RequestBody QueryRequest<RecordDoc> request) {

            assertThat(request.getQuery()).isInstanceOf(RecordDoc.class);
            return request;
        }
    }

    static class QueryDoc {

        @JsonAlias({"", " ", "legacy_name"})
        public String documentName;
    }

    static class ConstructorDoc {

        private final String documentName;

        @JsonCreator
        ConstructorDoc(@JsonProperty("documentName") @JsonAlias({"", "legacy_name"}) String documentName) {

            this.documentName = documentName;
        }

        public String getDocumentName() {

            return documentName;
        }
    }

    record RecordDoc(@JsonAlias({"", "legacy_name"}) String documentName) {
    }
}
