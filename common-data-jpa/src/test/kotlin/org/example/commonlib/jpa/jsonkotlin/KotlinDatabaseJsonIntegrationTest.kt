package org.example.commonlib.jpa.jsonkotlin

import com.dev.lib.web.model.QueryRequest
import com.fasterxml.jackson.annotation.JsonAlias
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate

@SpringBootTest(
    classes = [KotlinDatabaseJsonIntegrationTest.Application::class],
    properties = [
        "spring.application.name=kotlin-database-json-test",
        "spring.datasource.url=jdbc:h2:mem:kotlin_database_json;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
    ],
)
class KotlinDatabaseJsonIntegrationTest {

    @Autowired
    private lateinit var factory: EntityManagerFactory

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Test
    fun shouldRoundTripKotlinDataClassesAndGenericJson() {
        val document = JsonDocument().apply {
            id = 1L
            payload = Payload("report", false)
            request = QueryRequest<Payload>().apply { query = Payload("nested") }
        }
        transact { it.persist(document) }
        transact { manager ->
            val restored = manager.find(JsonDocument::class.java, 1L)
            assertThat(restored.payload).isEqualTo(Payload("report", false))
            assertThat(restored.request!!.query).isEqualTo(Payload("nested"))
            restored.payload = restored.payload!!.copy(documentName = "updated")
        }
        transact { manager ->
            assertThat(manager.find(JsonDocument::class.java, 1L).payload)
                .isEqualTo(Payload("updated", false))
        }
    }

    @Test
    fun shouldReadStoredAliasesAndEmptyQueryUsingKotlinDefaults() {
        jdbc.update(
            "insert into kotlin_json_document(id,payload,request) values (?,? format json,? format json)",
            2L,
            """{"document_name":"legacy","":"ignored"," ":"ignored"}""",
            """{"query":{}}""",
        )
        transact { manager ->
            val restored = manager.find(JsonDocument::class.java, 2L)
            assertThat(restored.payload).isEqualTo(Payload("legacy"))
            assertThat(restored.request!!.query).isEqualTo(Payload())
            assertThat(restored.request!!.page).isEqualTo(1)
            assertThat(restored.request!!.size).isEqualTo(20)
        }
    }

    private fun transact(action: (EntityManager) -> Unit) {
        factory.createEntityManager().use { manager ->
            manager.transaction.begin()
            try {
                action(manager)
                manager.transaction.commit()
            } catch (failure: Throwable) {
                if (manager.transaction.isActive) manager.transaction.rollback()
                throw failure
            }
        }
    }

    @SpringBootConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    class Application

    @Entity
    @Table(name = "kotlin_json_document")
    class JsonDocument {
        @field:Id
        var id: Long? = null

        @field:JdbcTypeCode(SqlTypes.JSON)
        @field:Column(columnDefinition = "json")
        var payload: Payload? = null

        @field:JdbcTypeCode(SqlTypes.JSON)
        @field:Column(columnDefinition = "json")
        var request: QueryRequest<Payload>? = null
    }

    data class Payload(
        @param:JsonAlias("", " ", "legacy_name")
        val documentName: String? = null,
        val active: Boolean = true,
    )
}
