package org.example;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class JavaEntity {
    @Id
    private Long id;
    private String name;
}
