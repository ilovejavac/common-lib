package org.example.commonlib.jpa.jsonmapping;

import com.dev.lib.jpa.entity.JpaEntity;
import jakarta.persistence.Entity;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.Column;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class JpaJsonColumnMappingTest {

    @ParameterizedTest
    @CsvSource({
            "org.hibernate.dialect.PostgreSQLDialect,jsonb",
            "org.hibernate.dialect.MySQLDialect,json",
            "org.hibernate.dialect.H2Dialect,json"
    })
    void shouldLetDatabaseDialectChooseAttributesColumnType(String dialect, String expectedType) {

        try (StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", dialect)
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .build()) {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(JsonEntity.class)
                    .buildMetadata();
            Column attributes = (Column) metadata.getEntityBinding(JsonEntity.class.getName())
                    .getProperty("attributes").getSelectables().getFirst();

            assertThat(attributes.getSqlType(metadata)).isEqualTo(expectedType);
        }
    }

    @Entity
    static class JsonEntity extends JpaEntity {
    }
}
