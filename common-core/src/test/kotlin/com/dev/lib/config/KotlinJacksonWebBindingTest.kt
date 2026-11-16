package com.dev.lib.config

import com.dev.lib.web.model.QueryRequest
import com.fasterxml.jackson.annotation.JsonAlias
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.WebApplicationContext

@SpringBootTest(classes = [KotlinJacksonWebBindingTest.Application::class])
class KotlinJacksonWebBindingTest {

    @Autowired
    private lateinit var context: WebApplicationContext

    private lateinit var mockMvc: MockMvc

    @BeforeEach
    fun setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build()
    }

    @Test
    fun shouldBindEmptyKotlinQueryWithConstructorDefaults() {
        mockMvc.perform(post("/binding/kotlin").contentType(MediaType.APPLICATION_JSON).content("""{"query":{}}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.query.documentName").doesNotExist())
            .andExpect(jsonPath("$.query.active").value(true))
            .andExpect(jsonPath("$.page").value(1))
            .andExpect(jsonPath("$.size").value(20))
    }

    @ParameterizedTest
    @ValueSource(strings = ["documentName", "document_name", "document-name", "DOCUMENT_NAME", "legacy_name"])
    fun shouldBindKotlinConstructorAndPropertyAliases(name: String) {
        mockMvc.perform(post("/binding/kotlin").contentType(MediaType.APPLICATION_JSON).content("""
            {"query":{"$name":"report","active":false},"order_by":[{"property":"documentName","direction":"DESC"}]}
        """.trimIndent()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.query.documentName").value("report"))
            .andExpect(jsonPath("$.query.active").value(false))
            .andExpect(jsonPath("$.orderBy[0].direction").value("DESC"))
    }

    @Test
    fun shouldBindRequiredKotlinConstructorParameter() {
        mockMvc.perform(post("/binding/kotlin-required").contentType(MediaType.APPLICATION_JSON)
            .content("""{"query":{"documentName":"report"}}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.query.documentName").value("report"))
    }

    @Test
    fun shouldIgnoreBlankKotlinConstructorAliases() {
        mockMvc.perform(post("/binding/kotlin").contentType(MediaType.APPLICATION_JSON)
            .content("""{"query":{"":"empty"," ":"blank","\t":"tab"}}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.query.documentName").doesNotExist())
            .andExpect(jsonPath("$.query.active").value(true))
    }

    @ParameterizedTest
    @ValueSource(strings = ["{}", """{"documentName":null}"""])
    fun shouldRejectMissingRequiredKotlinConstructorValues(query: String) {
        mockMvc.perform(post("/binding/kotlin-required").contentType(MediaType.APPLICATION_JSON)
            .content("""{"query":$query}"""))
            .andExpect(status().isBadRequest)
    }

    @SpringBootConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(BindingController::class)
    class Application

    interface QueryApi {

        @PostMapping("/binding/kotlin")
        fun query(@RequestBody request: QueryRequest<QueryDoc>): QueryRequest<QueryDoc>
    }

    @RestController
    class BindingController : QueryApi {

        override fun query(request: QueryRequest<QueryDoc>): QueryRequest<QueryDoc> {
            assertThat(request.query).isInstanceOf(QueryDoc::class.java)
            return request
        }

        @PostMapping("/binding/kotlin-required")
        fun required(@RequestBody request: QueryRequest<RequiredDoc>): QueryRequest<RequiredDoc> = request
    }

    data class QueryDoc(
        @param:JsonAlias("", " ", "\t", "legacy_name")
        @field:JsonAlias("", " ", "\t", "legacy_name")
        val documentName: String? = null,
        val active: Boolean = true,
    )

    data class RequiredDoc(val documentName: String)
}
