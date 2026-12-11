package org.example

import jakarta.persistence.Entity
import jakarta.persistence.Id

@Entity
class KotlinEntity(@Id var id: Long = 0, var name: String = "kotlin") {
    fun javaEntity(): JavaEntity = JavaEntity()
}
