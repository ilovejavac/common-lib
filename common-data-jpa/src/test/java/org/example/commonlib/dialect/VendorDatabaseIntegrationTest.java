package org.example.commonlib.dialect;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "VENDOR_JDBC_IT", matches = "true")
class VendorDatabaseIntegrationTest {

    @Test
    void shouldInitializeVendorMetadataAndExecuteSqlWithoutSchemaMutation() {
        try (var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.url", required("VENDOR_JDBC_URL"))
                .applySetting("hibernate.connection.username", required("VENDOR_JDBC_USER"))
                .applySetting("hibernate.connection.password", required("VENDOR_JDBC_PASSWORD"))
                .applySetting("hibernate.connection.driver_class", required("VENDOR_JDBC_DRIVER"))
                .applySetting("hibernate.dialect", required("VENDOR_JPA_DIALECT"))
                .applySetting("hibernate.hbm2ddl.auto", "none").build();
             var factory = new MetadataSources(registry).buildMetadata().buildSessionFactory();
             var session = factory.openSession()) {
            assertThat(session.createNativeQuery("select 1", Integer.class).getSingleResult()).isEqualTo(1);
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value;
    }
}
