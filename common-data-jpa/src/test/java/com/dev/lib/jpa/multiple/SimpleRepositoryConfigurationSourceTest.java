package com.dev.lib.jpa.multiple;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SimpleRepositoryConfigurationSourceTest {

    @Test
    void shouldPreserveEveryFrameworkDefaultAndOverrideDatasourceSettings() {
        var source = new SimpleRepositoryConfigurationSource(
                new String[]{"example.repositories"}, "ordersEntityManager", "ordersTransactionManager", false,
                new DefaultResourceLoader(), new StandardEnvironment(), new DefaultListableBeanFactory());
        var defaults = MergedAnnotation.of(EnableJpaRepositories.class)
                .asAnnotationAttributes(MergedAnnotation.Adapt.ANNOTATION_TO_MAP);
        var overridden = Set.of("basePackages", "entityManagerFactoryRef", "transactionManagerRef",
                "considerNestedRepositories");

        defaults.forEach((name, value) -> {
            if (!overridden.contains(name)) {
                if (value instanceof String text && text.isBlank()) {
                    assertThat(source.getAttribute(name, Object.class)).as(name).isEmpty();
                } else {
                    assertThat(source.getAttribute(name, Object.class).orElseThrow()).as(name).isEqualTo(value);
                }
            }
        });
        assertThat(source.getBasePackages()).containsExactly("example.repositories");
        assertThat(source.getAttribute("validateQueries", Boolean.class)).contains(true);
        assertThat(source.getAttribute("entityManagerFactoryRef")).contains("ordersEntityManager");
        assertThat(source.getAttribute("transactionManagerRef")).contains("ordersTransactionManager");
        assertThat(source.shouldConsiderNestedRepositories()).isFalse();
    }
}
