package com.dev.lib.mongo;

import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.security.util.SecurityContextHolder;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.dsl.BooleanExpression;
import org.springframework.data.domain.Page;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.querydsl.QuerydslPredicateExecutor;
import org.springframework.data.repository.NoRepositoryBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static com.dev.lib.mongo.RepositoryQuerySupport.ensureNonAggregateQuery;
import static com.dev.lib.mongo.RepositoryQuerySupport.getAllowedFields;
import static com.dev.lib.mongo.RepositoryQuerySupport.isEmptyPredicate;
import static com.dev.lib.mongo.RepositoryQuerySupport.resolvePageable;
import static com.dev.lib.mongo.RepositoryQuerySupport.resolveSort;
import static com.dev.lib.mongo.RepositoryQuerySupport.toBusinessPredicate;

@NoRepositoryBean
public interface BaseRepository<T extends MongoEntity>
        extends MongoRepository<T, Long>, QuerydslPredicateExecutor<T> {

    int BATCH_SIZE = 256;

    // ==================== 批量写入（分批）====================

    @Override
    default <S extends T> List<S> saveAll(Iterable<S> entities) {

        if (entities == null) {
            return Collections.emptyList();
        }
        List<S> result = new ArrayList<>();
        List<S> insertBatch = new ArrayList<>(BATCH_SIZE);

        for (S entity : entities) {
            if (entity == null) continue;
            if (entity.isNew()) {
                insertBatch.add(entity);
                if (insertBatch.size() >= BATCH_SIZE) {
                    result.addAll(insert(insertBatch));
                    insertBatch = new ArrayList<>(BATCH_SIZE);
                }
            } else {
                result.add(save(entity));
            }
        }
        if (!insertBatch.isEmpty()) {
            result.addAll(insert(insertBatch));
        }
        return result;
    }

    @Override
    default void deleteAllById(Iterable<? extends Long> ids) {

        if (ids == null) {
            return;
        }
        for (Long id : ids) {
            if (id != null) {
                deleteById(id);
            }
        }
    }

    default QueryBuilder<T> withDeleted() {

        return new QueryBuilder<>(this).withDeleted();
    }

    default QueryBuilder<T> onlyDeleted() {

        return new QueryBuilder<>(this).onlyDeleted();
    }

    // ==================== DSL 查询 ====================

    default Optional<T> load(DslQuery<T> query, BooleanExpression... expressions) {

        return load(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default Optional<T> load(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "load");
        Predicate predicate = toPredicate(deletedFilter, query, expressions);
        var sort = resolveSort(query);
        return findBy(predicate, q -> q.sortBy(sort).first());
    }

    default List<T> loads(DslQuery<T> query, BooleanExpression... expressions) {

        return loads(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default List<T> loads(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "loads");
        Predicate predicate = toPredicate(deletedFilter, query, expressions);

        if (query != null && query.getLimit() != null) {
            return findAll(predicate, query.toPageable(getAllowedFields(query))).getContent();
        }

        Iterable<T> result = query != null
                             ? findAll(predicate, resolveSort(query))
                             : findAll(predicate);

        return StreamSupport.stream(result.spliterator(), false).toList();
    }

    default Page<T> page(DslQuery<T> query, BooleanExpression... expressions) {

        return page(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default Page<T> page(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "page");
        return findAll(
                toPredicate(
                        deletedFilter,
                        query,
                        expressions
                ),
                resolvePageable(query)
        );
    }

    default boolean exists(DslQuery<T> query, BooleanExpression... expressions) {

        return exists(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default boolean exists(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "exists");
        return exists(toPredicate(
                deletedFilter,
                query,
                expressions
        ));
    }

    default long count(DslQuery<T> query, BooleanExpression... expressions) {

        return count(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default long count(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "count");
        return count(toPredicate(
                deletedFilter,
                query,
                expressions
        ));
    }

    default long delete(DslQuery<T> query, BooleanExpression... expressions) {

        return delete(DeletedFilter.EXCLUDE_DELETED, query, expressions);
    }

    default long delete(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        ensureNonAggregateQuery(query, "delete");
        Predicate businessPredicate = toBusinessPredicate(query, expressions);
        if (isEmptyPredicate(businessPredicate)) {
            throw new IllegalArgumentException("批量删除必须指定业务条件，防止误删全表");
        }
        if (deletedFilter == DeletedFilter.ONLY_DELETED) {
            return 0L;
        }
        Predicate predicate = RepositoryQuerySupport.withDeletedFilter(getClass(), deletedFilter, query, businessPredicate);
        return softDeleteEntities(findAll(predicate));
    }

    @Override
    default void deleteById(Long id) {

        if (id == null) {
            return;
        }
        findById(id).ifPresent(this::delete);
    }

    @Override
    default void delete(T entity) {

        if (entity == null) {
            return;
        }
        softDeleteEntities(List.of(entity));
    }

    @Override
    default void deleteAll(Iterable<? extends T> entities) {

        softDeleteEntities(entities);
    }

    @Override
    default void deleteAll() {

        deleteAll(loads(null));
    }

    private Predicate toPredicate(DeletedFilter deletedFilter, DslQuery<T> query, BooleanExpression... expressions) {

        return RepositoryQuerySupport.toPredicate(getClass(), deletedFilter, query, expressions);
    }

    private long softDeleteEntities(Iterable<? extends T> entities) {

        if (entities == null) {
            return 0L;
        }
        LocalDateTime now = LocalDateTime.now();
        Long userId = SecurityContextHolder.current().getId();
        List<T> activeEntities = new ArrayList<>(BATCH_SIZE);
        for (T entity : entities) {
            if (entity == null || entity.getDeletedAt() != null) {
                continue;
            }
            entity.setDeletedAt(now);
            entity.setUpdatedAt(now);
            entity.setModifierId(userId);
            activeEntities.add(entity);
        }
        if (activeEntities.isEmpty()) {
            return 0L;
        }
        // Prepare all candidates before callbacks can reset deletion state on new entities.
        // Keep one saveAll delegation so repository overrides retain the same operation boundary.
        saveAll(activeEntities);
        return activeEntities.size();
    }

}
