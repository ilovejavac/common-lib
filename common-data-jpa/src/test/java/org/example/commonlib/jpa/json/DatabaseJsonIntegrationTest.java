package org.example.commonlib.jpa.json;

import com.dev.lib.web.model.QueryRequest;
import com.dev.lib.web.sensitive.Sensitive;
import com.dev.lib.web.sensitive.SensitiveType;
import com.dev.lib.web.serialize.PopulateField;
import com.dev.lib.web.serialize.PopulateContextHolder;
import com.dev.lib.config.JacksonSupport;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = DatabaseJsonIntegrationTest.Application.class,
        properties = {
                "spring.application.name=database-json-test",
                "spring.datasource.url=jdbc:h2:mem:database_json;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.open-in-view=false"
        }
)
class DatabaseJsonIntegrationTest {

    @Autowired
    private EntityManagerFactory factory;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper mapper;

    @AfterEach
    void clearPopulateContext() {

        PopulateContextHolder.clear();
    }

    @Test
    void shouldUseSpringMapperForHibernateJsonColumns() {

        Object formatMapper = factory.unwrap(SessionFactoryImplementor.class)
                .getSessionFactoryOptions().getJsonFormatMapper();
        assertThat(formatMapper).isInstanceOf(Jackson3JsonFormatMapper.class);
        assertThat(ReflectionTestUtils.getField(formatMapper, "jsonMapper"))
                .isSameAs(JacksonSupport.persistenceMapper()).isNotSameAs(mapper);
        assertThat(factory.getProperties().get("hibernate.type.json_format_mapper")).isSameAs(formatMapper);
        assertThat(mapper.version().getMajorVersion()).isEqualTo(3);
    }

    @Test
    void shouldPersistAndReloadConstructorRecordAndGenericJson() {

        JsonDocument document = new JsonDocument();
        document.id = 1L;
        document.payload = new ConstructorPayload("report", new BigDecimal("9.1"), Instant.parse("2026-03-11T04:05:06Z"));
        document.recordPayload = new RecordPayload("record");
        document.request = new QueryRequest<>();
        document.request.setQuery(new RecordPayload("nested"));
        document.attributes = new LinkedHashMap<>(Map.of("tags", List.of("java", "kotlin"), "enabled", true));
        transact(manager -> manager.persist(document));

        String stored = jdbc.queryForObject("select payload from json_document where id=1", String.class);
        assertThat(stored).contains("\"documentName\":\"report\"", "\"amount\":9.1", "2026-03-11T04:05:06Z");
        transact(manager -> {
            JsonDocument restored = manager.find(JsonDocument.class, 1L);
            assertThat(restored.payload.getDocumentName()).isEqualTo("report");
            assertThat(restored.payload.getAmount()).isEqualByComparingTo("9.1");
            assertThat(restored.payload.getCreatedAt()).isEqualTo(document.payload.getCreatedAt());
            assertThat(restored.recordPayload.documentName()).isEqualTo("record");
            assertThat(restored.request.getQuery()).isInstanceOf(RecordPayload.class);
            assertThat(restored.request.getQuery().documentName()).isEqualTo("nested");
            assertThat(restored.attributes).containsEntry("tags", List.of("java", "kotlin"));
        });
    }

    @Test
    void shouldReadExistingJsonWithAliasesBlankKeysAndEmptyGenericQuery() {

        jdbc.update("insert into json_document(id,payload,record_payload,request,attributes) values (?,? format json,? format json,? format json,? format json)",
                2L,
                "{\"legacy_name\":\"legacy\",\"\":\"ignored\",\" \":\"ignored\",\"amount\":1.5,\"created_at\":\"2026-03-11 12:05:06\"}",
                "{\"document_name\":\"record\"}",
                "{\"query\":{},\"order_by\":[{\"property\":\"documentName\",\"direction\":\"DESC\"}]}",
                "{\"nested\":{\"count\":3}}");

        transact(manager -> {
            JsonDocument restored = manager.find(JsonDocument.class, 2L);
            assertThat(restored.payload.getDocumentName()).isEqualTo("legacy");
            assertThat(restored.payload.getAmount()).isEqualByComparingTo("1.5");
            assertThat(restored.payload.getCreatedAt()).isEqualTo(Instant.parse("2026-03-11T04:05:06Z"));
            assertThat(restored.recordPayload.documentName()).isEqualTo("record");
            assertThat(restored.request.getQuery()).isInstanceOf(RecordPayload.class);
            assertThat(restored.request.getQuery().documentName()).isNull();
            assertThat(restored.request.getPage()).isEqualTo(1);
            assertThat(restored.request.getOrderBy()).hasSize(1);
            restored.payload = new ConstructorPayload("updated", new BigDecimal("2.5"), restored.payload.getCreatedAt());
            restored.attributes.put("updated", true);
        });
        transact(manager -> {
            JsonDocument updated = manager.find(JsonDocument.class, 2L);
            assertThat(updated.payload.getDocumentName()).isEqualTo("updated");
            assertThat(updated.attributes).containsEntry("updated", true);
        });
    }

    @Test
    void shouldRoundTripNullJsonColumns() {

        JsonDocument document = new JsonDocument();
        document.id = 3L;
        transact(manager -> manager.persist(document));
        transact(manager -> {
            JsonDocument restored = manager.find(JsonDocument.class, 3L);
            assertThat(restored.payload).isNull();
            assertThat(restored.recordPayload).isNull();
            assertThat(restored.request).isNull();
            assertThat(restored.attributes).isNull();
        });
    }

    @Test
    void shouldPreserveStoredValuesWithoutWebPresentationRules() {

        PopulateContextHolder.preload("user", Set.of(7L), keys -> Map.of(7L, Map.of("name", "Ada")));
        StoragePayload payload = new StoragePayload();
        payload.amount = new BigDecimal("9.123456789");
        payload.identifier = 9007199254740992L;
        payload.createdAt = Instant.parse("2026-03-11T04:05:06.123456789Z");
        payload.localDateTime = LocalDateTime.parse("2026-03-11T12:05:06.123456789");
        payload.localTime = LocalTime.parse("12:05:06.123456789");
        payload.offsetDateTime = OffsetDateTime.parse("2026-03-11T06:05:06.123456789+02:00");
        payload.phone = "13812345678";
        payload.ownerId = 7L;
        payload.values = new LinkedHashMap<>();
        payload.values.put("absent", null);
        JsonDocument document = new JsonDocument();
        document.id = 4L;
        document.storage = payload;
        transact(manager -> manager.persist(document));

        String stored = jdbc.queryForObject("select storage from json_document where id=4", String.class);
        assertThat(stored).contains("\"amount\":9.123456789", "\"identifier\":9007199254740992", "13812345678",
                "2026-03-11T04:05:06.123456789Z", "\"absent\":null", "\"optionalNote\":null");
        assertThat(stored).doesNotContain("ownerIdInfo", "138****5678");
        transact(manager -> {
            StoragePayload restored = manager.find(JsonDocument.class, 4L).storage;
            assertThat(restored.amount).isEqualByComparingTo(payload.amount);
            assertThat(restored.identifier).isEqualTo(payload.identifier);
            assertThat(restored.createdAt).isEqualTo(payload.createdAt);
            assertThat(restored.localDateTime).isEqualTo(payload.localDateTime);
            assertThat(restored.localTime).isEqualTo(payload.localTime);
            assertThat(restored.offsetDateTime).isEqualTo(payload.offsetDateTime);
            assertThat(restored.phone).isEqualTo(payload.phone);
            assertThat(restored.values).containsKey("absent");
            assertThat(restored.values.get("absent")).isNull();
        });
    }

    private void transact(Consumer<EntityManager> action) {

        try (EntityManager manager = factory.createEntityManager()) {
            manager.getTransaction().begin();
            try {
                action.accept(manager);
                manager.getTransaction().commit();
            } catch (RuntimeException | Error failure) {
                if (manager.getTransaction().isActive()) {
                    manager.getTransaction().rollback();
                }
                throw failure;
            }
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class Application {
    }

    @Entity
    @Table(name = "json_document")
    public static class JsonDocument {

        @Id
        public Long id;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(columnDefinition = "json")
        public ConstructorPayload payload;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(columnDefinition = "json")
        public RecordPayload recordPayload;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(columnDefinition = "json")
        public QueryRequest<RecordPayload> request;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(columnDefinition = "json")
        public Map<String, Object> attributes;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(columnDefinition = "json")
        public StoragePayload storage;
    }

    public static class StoragePayload {

        public BigDecimal amount;
        public Long identifier;
        public Instant createdAt;
        public LocalDateTime localDateTime;
        public LocalTime localTime;
        public OffsetDateTime offsetDateTime;

        @Sensitive(type = SensitiveType.PHONE)
        public String phone;

        @PopulateField(loader = "user")
        public Long ownerId;

        public String optionalNote;
        public Map<String, Object> values;
    }

    public record RecordPayload(@JsonAlias({"", " ", "legacy_name"}) String documentName) {
    }

    public static class ConstructorPayload {

        private final String documentName;
        private final BigDecimal amount;
        private final Instant createdAt;

        @JsonCreator
        public ConstructorPayload(
                @JsonProperty("documentName") @JsonAlias({"", " ", "legacy_name"}) String documentName,
                @JsonProperty("amount") BigDecimal amount,
                @JsonProperty("createdAt") Instant createdAt
        ) {

            this.documentName = documentName;
            this.amount = amount;
            this.createdAt = createdAt;
        }

        public String getDocumentName() {

            return documentName;
        }

        public BigDecimal getAmount() {

            return amount;
        }

        public Instant getCreatedAt() {

            return createdAt;
        }
    }
}
