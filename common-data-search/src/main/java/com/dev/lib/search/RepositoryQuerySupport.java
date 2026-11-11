package com.dev.lib.search;

import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.entity.dsl.core.DslQueryFieldResolver;
import com.dev.lib.entity.dsl.core.QueryFieldMerger;
import com.dev.lib.search.dsl.PredicateAssembler;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** DSL conversion, safety checks and entity metadata for the repository facade. */
final class RepositoryQuerySupport {

    private static final int DEFAULT_PAGE_SIZE = 128;
    private static final Query[] NO_EXTRA_QUERIES = new Query[0];

    private static final ClassValue<Map<String, Class<?>>> FIELD_TYPES = new ClassValue<>() {
        @Override
        protected Map<String, Class<?>> computeValue(Class<?> entityClass) {

            Map<String, Class<?>> types = new LinkedHashMap<>();
            for (Class<?> current = entityClass; current != null && current != Object.class; current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    types.putIfAbsent(field.getName(), field.getType());
                }
            }
            return Collections.unmodifiableMap(types);
        }
    };

    private RepositoryQuerySupport() {
    }

    static Map<String, Class<?>> fieldTypes(Class<?> entityClass) {

        return FIELD_TYPES.get(entityClass);
    }

    static <T extends SearchEntity> Query toQuery(DslQuery<T> query, Query... extraQueries) {

        return PredicateAssembler.assemble(query, resolveFields(query), normalizeExtras(extraQueries));
    }

    static <T extends SearchEntity> Query toDeleteQuery(DslQuery<T> query, Query... extraQueries) {

        ensureNonAggregateQuery(query, "delete");
        Collection<QueryFieldMerger.FieldMetaValue> fields = resolveFields(query);
        Query[] extras = normalizeExtras(extraQueries);
        if (fields.isEmpty() && Arrays.stream(extras).noneMatch(Objects::nonNull)) {
            throw new IllegalArgumentException("批量删除必须指定业务条件，防止误删全表");
        }
        return PredicateAssembler.assemble(query, fields, extras);
    }

    static Pageable resolvePageable(DslQuery<?> query, Set<String> allowedFields) {

        return query == null
                ? PageRequest.of(0, DEFAULT_PAGE_SIZE, Sort.by(Sort.Order.desc("id")))
                : query.toPageable(allowedFields);
    }

    static void ensureNonAggregateQuery(DslQuery<?> query, String operation) {

        if (query != null && query.hasAgg()) {
            throw new IllegalStateException("检测到 agg() 聚合配置，" + operation + " 不支持聚合查询");
        }
    }

    private static Collection<QueryFieldMerger.FieldMetaValue> resolveFields(DslQuery<?> query) {

        return query == null ? List.of() : DslQueryFieldResolver.resolveMerged(
                query, DslQueryFieldResolver.OverridePolicy.EXTERNAL_OVERRIDE_SELF);
    }

    private static Query[] normalizeExtras(Query[] extraQueries) {

        return extraQueries == null ? NO_EXTRA_QUERIES : extraQueries;
    }
}
