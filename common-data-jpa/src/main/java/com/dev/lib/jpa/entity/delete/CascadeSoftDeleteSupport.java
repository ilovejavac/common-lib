package com.dev.lib.jpa.entity.delete;

import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.jpa.entity.BaseRepositoryImpl;
import com.dev.lib.jpa.entity.JpaEntity;
import com.dev.lib.jpa.entity.QueryContext;
import com.dev.lib.jpa.entity.query.RepositoryPredicateSupport;
import com.dev.lib.security.util.SecurityContextHolder;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.CollectionExpression;
import com.querydsl.core.types.EntityPath;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.NumberPath;
import com.querydsl.core.types.dsl.PathBuilder;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.JPQLSubQuery;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import org.hibernate.FlushMode;
import org.hibernate.Session;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

public final class CascadeSoftDeleteSupport {

    private CascadeSoftDeleteSupport() {

    }

    public static <T extends JpaEntity> long delete(
            BaseRepositoryImpl<T> repository,
            DslQuery<T> dslQuery,
            BooleanExpression... expressions
    ) {

        return delete(repository, new QueryContext(), dslQuery, expressions);
    }

    public static <T extends JpaEntity> long delete(
            BaseRepositoryImpl<T> repository,
            QueryContext context,
            DslQuery<T> dslQuery,
            BooleanExpression... expressions
    ) {

        Predicate businessPredicate = RepositoryPredicateSupport.toPredicate(dslQuery, expressions);
        if (RepositoryPredicateSupport.isEmptyPredicate(businessPredicate)) {
            throw new IllegalArgumentException("批量删除必须指定业务条件，防止误删全表");
        }
        if (context.hasLock()) {
            throw new IllegalStateException("delete 不支持锁查询，锁仅适用于 load/loads");
        }
        if (context.getDeletedFilter() == QueryContext.DeletedFilter.ONLY_DELETED) {
            return 0L;
        }

        return deleteScoped(repository, businessPredicate);
    }

    public static <T extends JpaEntity> void deleteEntity(BaseRepositoryImpl<T> repository, T entity) {

        BooleanExpression identity = identityCondition(repository, entity);
        if (identity == null) {
            return;
        }
        deleteScoped(repository, identity);
    }

    private static <T extends JpaEntity> long deleteScoped(BaseRepositoryImpl<T> repository, Predicate businessPredicate) {

        Predicate condition = activeCondition(repository.getPathBuilder(), RepositoryPredicateSupport.applyPlugins(
                repository.getPathBuilder(), repository.getPath(), businessPredicate
        ));
        // Flush pending changes before bulk SQL, then avoid repeating dirty checks for every cascade node.
        repository.getEntityManager().flush();
        Session session = repository.getEntityManager().unwrap(Session.class);
        FlushMode originalFlushMode = session.getHibernateFlushMode();
        session.setHibernateFlushMode(FlushMode.COMMIT);
        try {
            long childrenAffected = cascadeSoftDeleteChildren(
                    repository,
                    repository.getEntityClass(),
                    repository.getPathBuilder(),
                    condition,
                    new HashSet<>()
            );
            long affected = executeSoftDeleteUpdate(repository, repository.getPath(), repository.getPathBuilder(), condition);
            if (affected > 0 || childrenAffected > 0) {
                repository.getEntityManager().clear();
            }
            return affected;
        } finally {
            session.setHibernateFlushMode(originalFlushMode);
        }
    }

    private static <T extends JpaEntity> BooleanExpression identityCondition(BaseRepositoryImpl<T> repository, T entity) {

        if (entity == null) {
            return null;
        }
        if (entity.getId() != null) {
            return repository.getIdPath().eq(entity.getId());
        }
        String bizId = entity.getBizId();
        if (bizId != null && !bizId.isBlank()) {
            return repository.getPathBuilder().getString("bizId").eq(bizId);
        }
        return null;
    }

    private static Predicate activeCondition(PathBuilder<?> pathBuilder, Predicate condition) {

        BooleanBuilder where = new BooleanBuilder(pathBuilder.getNumber("deleted", Long.class).eq(0L));
        if (condition != null) {
            where.and(condition);
        }
        return where;
    }

    private static long executeSoftDeleteUpdate(BaseRepositoryImpl<?> repository, EntityPath<?> path, PathBuilder<?> pathBuilder, Predicate condition) {

        return repository.getQueryFactory().update(path)
                .set(pathBuilder.getNumber("deleted", Long.class), pathBuilder.getNumber("id", Long.class))
                .set(pathBuilder.getDateTime("updatedAt", java.time.LocalDateTime.class), java.time.LocalDateTime.now())
                .set(pathBuilder.getNumber("modifierId", Long.class), SecurityContextHolder.getUserId())
                .where(condition)
                .execute();
    }

    private static long cascadeSoftDeleteChildren(
            BaseRepositoryImpl<?> repository,
            Class<?> sourceClass,
            PathBuilder<?> sourcePath,
            Predicate sourcePredicate,
            Set<Class<?>> visiting
    ) {

        if (!JpaEntity.class.isAssignableFrom(sourceClass) || !visiting.add(sourceClass)) {
            return 0L;
        }

        long affected = 0L;
        try {
            for (Field field : CascadeFieldResolver.getCascadeFields(sourceClass)) {
                Class<?> targetClass = resolveTargetEntity(field);
                if (targetClass == null || !JpaEntity.class.isAssignableFrom(targetClass)) {
                    continue;
                }

                PathBuilder<?> targetPath              = CascadeFieldResolver.createPathBuilder(targetClass);
                Predicate      targetRelationPredicate = buildCascadeTargetPredicate(
                        sourcePath,
                        sourcePredicate,
                        field,
                        targetClass,
                        targetPath
                );
                if (targetRelationPredicate == null) {
                    continue;
                }

                Predicate targetPredicate = activeCondition(targetPath, targetRelationPredicate);
                affected += cascadeSoftDeleteChildren(repository, targetClass, targetPath, targetPredicate, visiting);
                affected += executeSoftDeleteUpdate(repository, targetPath, targetPath, targetPredicate);
            }
        } finally {
            visiting.remove(sourceClass);
        }
        return affected;
    }

    private static Predicate buildCascadeTargetPredicate(
            PathBuilder<?> sourcePath,
            Predicate sourcePredicate,
            Field field,
            Class<?> targetClass,
            PathBuilder<?> targetPath
    ) {

        if (Collection.class.isAssignableFrom(field.getType())) {
            return collectionTargetPredicate(sourcePath, sourcePredicate, field, targetClass, targetPath);
        }

        OneToOne oneToOne = field.getAnnotation(OneToOne.class);
        if (oneToOne != null && oneToOne.mappedBy() != null && !oneToOne.mappedBy().isBlank()) {
            return inverseSingleTargetPredicate(sourcePath, sourcePredicate, oneToOne.mappedBy(), targetPath);
        }

        if (field.isAnnotationPresent(OneToOne.class) || field.isAnnotationPresent(ManyToOne.class)) {
            return owningSingleTargetPredicate(sourcePath, sourcePredicate, field.getName(), targetClass, targetPath);
        }

        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Predicate collectionTargetPredicate(
            PathBuilder<?> sourcePath,
            Predicate sourcePredicate,
            Field field,
            Class<?> targetClass,
            PathBuilder<?> targetPath
    ) {

        PathBuilder<?>       targetAlias    = new PathBuilder(targetClass, "__cascade_" + field.getName());
        CollectionExpression collectionPath = collectionPath(sourcePath, field, targetClass);
        JPQLSubQuery<Long> targetIds = JPAExpressions
                .select(targetAlias.getNumber("id", Long.class))
                .from(sourcePath)
                .join(collectionPath, (Path) targetAlias)
                .where(sourcePredicate);

        return targetPath.getNumber("id", Long.class).in(targetIds);
    }

    private static Predicate owningSingleTargetPredicate(
            PathBuilder<?> sourcePath,
            Predicate sourcePredicate,
            String fieldName,
            Class<?> targetClass,
            PathBuilder<?> targetPath
    ) {

        PathBuilder<?>   relationPath = sourcePath.get(fieldName, targetClass);
        NumberPath<Long> relationId   = relationPath.getNumber("id", Long.class);
        JPQLSubQuery<Long> targetIds = JPAExpressions
                .select(relationId)
                .from(sourcePath)
                .where(sourcePredicate, relationId.isNotNull());

        return targetPath.getNumber("id", Long.class).in(targetIds);
    }

    private static Predicate inverseSingleTargetPredicate(
            PathBuilder<?> sourcePath,
            Predicate sourcePredicate,
            String mappedBy,
            PathBuilder<?> targetPath
    ) {

        NumberPath<Long> sourceId = sourcePath.getNumber("id", Long.class);
        JPQLSubQuery<Long> sourceIds = JPAExpressions
                .select(sourceId)
                .from(sourcePath)
                .where(sourcePredicate);

        return targetPath.get(mappedBy, sourcePath.getType())
                .getNumber("id", Long.class)
                .in(sourceIds);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static CollectionExpression collectionPath(PathBuilder<?> sourcePath, Field field, Class<?> targetClass) {

        return sourcePath.getCollection(field.getName(), (Class) targetClass);
    }

    private static Class<?> resolveTargetEntity(Field field) {

        Class<?> fieldType = field.getType();
        if (!Collection.class.isAssignableFrom(fieldType)) {
            return fieldType;
        }

        if (!(field.getGenericType() instanceof ParameterizedType parameterizedType)) {
            return null;
        }
        Type[] typeArguments = parameterizedType.getActualTypeArguments();
        if (typeArguments.length == 0) {
            return null;
        }
        Type typeArgument = typeArguments[0];
        if (typeArgument instanceof Class<?> targetClass) {
            return targetClass;
        }
        if (typeArgument instanceof WildcardType wildcard) {
            Type[] upperBounds = wildcard.getUpperBounds();
            if (upperBounds.length > 0 && upperBounds[0] instanceof Class<?> targetClass) {
                return targetClass;
            }
        }
        return null;
    }

}
