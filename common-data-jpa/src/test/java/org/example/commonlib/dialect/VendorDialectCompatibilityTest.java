package org.example.commonlib.dialect;

import com.dev.lib.jpa.multiple.JpaDialect;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.query.spi.Limit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.hibernate.tool.schema.internal.SchemaCreatorImpl;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VendorDialectCompatibilityTest {

    @ParameterizedTest
    @EnumSource(value = JpaDialect.class, names = {"DM", "KINGBASE"})
    void shouldInitializeTypesMetadataAndGenerateSqlWithoutDatabase(JpaDialect vendor) {
        try (var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", vendor.resolveDatabasePlatform(null, null))
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.hbm2ddl.auto", "none")
                .build()) {
            var metadata = new MetadataSources(registry).addAnnotatedClass(DialectRecord.class).buildMetadata();
            var dialect = metadata.getDatabase().getDialect();
            assertThat(dialect.getLimitHandler().processSql("select id from dialect_record", new Limit(5, 10)))
                    .isNotEqualTo("select id from dialect_record");
            var commands = new SchemaCreatorImpl(registry).generateCreationCommands(metadata, false);
            assertThat(commands).anySatisfy(command -> assertThat(command.toLowerCase())
                    .contains("create table dialect_record", "amount", "created", "payload"));
            try (var factory = metadata.buildSessionFactory()) {
                assertThat(factory.getMetamodel().entity(DialectRecord.class)).isNotNull();
                var statement = new AtomicReference<String>();
                try (var session = factory.withOptions().connection(org.mockito.Mockito.mock(java.sql.Connection.class))
                        .statementInspector((java.util.function.UnaryOperator<String>) sql -> {
                    statement.set(sql);
                    throw new CapturedSql();
                }).openSession()) {
                    assertThatThrownBy(() -> session.createSelectionQuery(
                                    "select record.id from DialectRecord record where record.amount > :amount order by record.created", Long.class)
                            .setParameter("amount", BigDecimal.ONE).setFirstResult(1).setMaxResults(2).getResultList())
                            .isInstanceOf(CapturedSql.class);
                    assertThat(statement.get()).contains("dialect_record", "amount", "order by");
                }
            }
        }
    }

    @Entity(name = "DialectRecord")
    @Table(name = "dialect_record")
    static class DialectRecord {
        @Id
        Long id;
        String name;
        BigDecimal amount;
        LocalDateTime created;
        byte[] payload;
        Boolean enabled;
        @JdbcTypeCode(SqlTypes.JSON)
        Map<String, Object> attributes;
    }

    static class CapturedSql extends RuntimeException { }
}
