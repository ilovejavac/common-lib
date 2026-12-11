package org.example

import jakarta.persistence.Entity
import jakarta.persistence.Id
import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions.assertThat

class KotlinCompilationTest {
    @Test
    fun shouldCompileKotlinTestsAndTestOnlyKapt() {
        assertThat(QTestOnlyEntity.testOnlyEntity.id.metadata.name).isEqualTo("id")
        assertThat(KotlinEntity().name).isEqualTo("kotlin")
    }
}

@Entity
class TestOnlyEntity(@Id var id: Long = 0)
