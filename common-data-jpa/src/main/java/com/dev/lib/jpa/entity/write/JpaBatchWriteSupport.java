package com.dev.lib.jpa.entity.write;

import com.dev.lib.jpa.entity.JpaEntity;
import jakarta.persistence.EntityManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class JpaBatchWriteSupport {

    private JpaBatchWriteSupport() {
    }

    public static <T extends JpaEntity> List<T> saveAll(
            EntityManager entityManager,
            int batchSize,
            Iterable<T> entities
    ) {

        Objects.requireNonNull(entities, "entities must not be null");
        List<T> saved = new ArrayList<>();
        List<T> managedBatch = new ArrayList<>(batchSize);

        for (T entity : entities) {
            Objects.requireNonNull(entity, "entities must not contain null");
            T managed;
            if (entity.isNew()) {
                entityManager.persist(entity);
                managed = entity;
            } else {
                managed = entityManager.merge(entity);
            }
            saved.add(managed);
            managedBatch.add(managed);

            if (managedBatch.size() == batchSize) {
                flushAndDetach(entityManager, managedBatch);
            }
        }

        if (!managedBatch.isEmpty()) {
            flushAndDetach(entityManager, managedBatch);
        }
        return saved;
    }

    private static void flushAndDetach(EntityManager entityManager, List<? extends JpaEntity> entities) {

        entityManager.flush();
        // 只释放本批实体，保留外层事务中其他实体的脏检查。
        entities.forEach(entityManager::detach);
        entities.clear();
    }
}
