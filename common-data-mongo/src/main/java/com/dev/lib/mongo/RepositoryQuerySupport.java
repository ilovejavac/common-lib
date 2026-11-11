package com.dev.lib.mongo;

import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.entity.dsl.core.DslQueryFieldResolver;
import com.dev.lib.entity.dsl.core.FieldMetaCache;
import com.dev.lib.entity.dsl.core.QueryFieldMerger;
import com.dev.lib.mongo.dsl.EntityPathManager;
import com.dev.lib.mongo.dsl.PredicateAssembler;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.EntityPathBase;
import com.querydsl.core.types.dsl.PathBuilder;
import org.springframework.core.ResolvableType;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;

/** Internal query preparation shared by repository reads and guarded soft deletes. */
final class RepositoryQuerySupport {

    private static final ClassValue<Class<?>> ENTITY_TYPES = new ClassValue<>() {
        @Override
        protected Class<?> computeValue(Class<?> repositoryClass) {

            Class<?> entityClass = ResolvableType.forClass(repositoryClass)
                    .as(BaseRepository.class).resolveGeneric(0);
            return entityClass == null ? MongoEntity.class : entityClass;
        }
    };

    private RepositoryQuerySupport() {

    }

    static <T extends MongoEntity> Predicate toPredicate(
            Class<?> repositoryClass, DeletedFilter deletedFilter, DslQuery<T> query,
            BooleanExpression... expressions
    ) {

        return withDeletedFilter(repositoryClass, deletedFilter, query, toBusinessPredicate(query, expressions));
    }

    static <T extends MongoEntity> Predicate withDeletedFilter(
            Class<?> repositoryClass, DeletedFilter deletedFilter, DslQuery<T> query, Predicate businessPredicate
    ) {

        BooleanBuilder builder = new BooleanBuilder();
        if (deletedFilter != DeletedFilter.INCLUDE_DELETED) {
            Class<?> entityClass = query == null ? ENTITY_TYPES.get(repositoryClass)
                    : FieldMetaCache.getMeta(query.getClass()).entityClass();
            EntityPathBase<?> entityPath = EntityPathManager.getEntityPath(entityClass);
            PathBuilder<?> path = new PathBuilder<>(entityPath.getType(), entityPath.getMetadata());
            builder.and(deletedFilter == DeletedFilter.ONLY_DELETED
                    ? path.getDateTime("deletedAt", LocalDateTime.class).isNotNull()
                    : path.getDateTime("deletedAt", LocalDateTime.class).isNull());
        }
        return builder.and(businessPredicate).getValue();
    }

    static <T extends MongoEntity> Predicate toBusinessPredicate(DslQuery<T> query, BooleanExpression... expressions) {

        BooleanExpression[] safeExpressions = expressions == null ? new BooleanExpression[0] : expressions;
        Collection<QueryFieldMerger.FieldMetaValue> fields = query == null ? null
                : DslQueryFieldResolver.resolveMerged(query, DslQueryFieldResolver.OverridePolicy.EXTERNAL_OVERRIDE_SELF);
        return PredicateAssembler.assemble(query, fields, safeExpressions);
    }

    static Set<String> getAllowedFields(DslQuery<?> query) {

        return query == null ? Collections.emptySet() : FieldMetaCache.getMeta(query.getClass()).entityFieldNames();
    }

    static Sort resolveSort(DslQuery<?> query) {

        return query == null ? Sort.unsorted() : query.toSort(getAllowedFields(query));
    }

    static PageRequest resolvePageable(DslQuery<?> query) {

        if (query == null) {
            return PageRequest.of(0, 128, Sort.by(Sort.Order.desc("id")));
        }
        Pageable pageable = query.toPageable(getAllowedFields(query));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
    }

    static void ensureNonAggregateQuery(DslQuery<?> query, String operation) {

        if (query != null && query.hasAgg()) {
            throw new IllegalStateException("检测到 agg() 聚合配置，" + operation + " 不支持聚合查询");
        }
    }

    static boolean isEmptyPredicate(Predicate predicate) {

        return predicate == null || predicate instanceof BooleanBuilder builder && !builder.hasValue();
    }
}
