package org.example;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JavaCompilationTest {
    @Test
    void shouldCompileJavaTestsAndBothGeneratedEntityPaths() {
        var entity = new KotlinEntity();
        var javaEntity = entity.javaEntity();
        javaEntity.setName("java");
        assertThat(javaEntity.getName()).isEqualTo("java");
        assertThat(QJavaEntity.javaEntity.name.getMetadata().getName()).isEqualTo("name");
        assertThat(QKotlinEntity.kotlinEntity.name.getMetadata().getName()).isEqualTo("name");
    }
}
