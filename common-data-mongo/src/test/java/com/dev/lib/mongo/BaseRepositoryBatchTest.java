package com.dev.lib.mongo;

import com.dev.lib.entity.dsl.ConditionIgnore;
import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.entity.dsl.QueryWhere;
import com.dev.lib.security.util.SecurityContextHolder;
import com.dev.lib.security.util.UserDetails;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.dsl.EntityPathBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BaseRepositoryBatchTest {

    private CapturingHandler handler;
    private TestRepository repository;

    @BeforeEach
    void setUp() {

        handler = new CapturingHandler();
        repository = (TestRepository) Proxy.newProxyInstance(
                TestRepository.class.getClassLoader(), new Class<?>[]{TestRepository.class}, handler);
    }

    @Test
    void saveAllShouldBatchInsertsAndPreserveExistingMixedResultOrder() {

        List<BatchMongoEntity> fresh = IntStream.range(0, 257).mapToObj(i -> new BatchMongoEntity()).toList();
        BatchMongoEntity existing = persisted(1L);
        List<BatchMongoEntity> input = new ArrayList<>(fresh);
        input.add(1, existing);
        input.add(2, null);

        List<BatchMongoEntity> result = repository.saveAll(input);

        assertThat(handler.inserts).extracting(List::size).containsExactly(256, 1);
        assertThat(handler.saved).containsExactly(existing);
        List<BatchMongoEntity> expected = new ArrayList<>();
        expected.add(existing);
        expected.addAll(fresh);
        assertThat(result).containsExactlyElementsOf(expected);
    }

    @Test
    void nullAndEmptyWritesShouldNotReachPersistence() {

        assertThat(repository.saveAll(null)).isEmpty();
        assertThat(repository.saveAll(Arrays.asList(null, null))).isEmpty();
        repository.deleteAll((Iterable<BatchMongoEntity>) null);
        repository.deleteAll(Arrays.asList(null, null));
        repository.deleteAllById(null);
        repository.deleteById(null);

        assertThat(handler.saved).isEmpty();
        assertThat(handler.inserts).isEmpty();
        assertThat(handler.loadedIds).isEmpty();
    }

    @Test
    void softDeleteShouldSkipDeletedAndRepeatedEntitiesAndSetAuditFields() {

        BatchMongoEntity active = persisted(1L);
        BatchMongoEntity deleted = persisted(2L);
        LocalDateTime previousDeletion = LocalDateTime.of(2020, 1, 1, 0, 0);
        deleted.setDeletedAt(previousDeletion);

        SecurityContextHolder.with(UserDetails.builder().id(73L).build(),
                () -> repository.deleteAll(Arrays.asList(active, null, deleted, active)));

        assertThat(handler.saved).containsExactly(active);
        assertThat(active.getDeletedAt()).isNotNull().isEqualTo(active.getUpdatedAt());
        assertThat(active.getModifierId()).isEqualTo(73L);
        assertThat(deleted.getDeletedAt()).isEqualTo(previousDeletion);
        assertThat(deleted.getUpdatedAt()).isNull();
    }

    @Test
    void softDeleteShouldPrepareInputOnceBeforeDelegatingToSaveAll() {

        List<BatchMongoEntity> entities = IntStream.rangeClosed(1, 513)
                .mapToObj(i -> persisted((long) i)).toList();
        AtomicInteger iterations = new AtomicInteger();
        Iterable<BatchMongoEntity> source = () -> {
            assertThat(iterations.incrementAndGet()).isEqualTo(1);
            return new Iterator<>() {
                private int index;

                @Override
                public boolean hasNext() {

                    return index < entities.size();
                }

                @Override
                public BatchMongoEntity next() {

                    assertThat(handler.saveBatches).isEmpty();
                    return entities.get(index++);
                }
            };
        };

        repository.deleteAll(source);

        assertThat(handler.saved).containsExactlyElementsOf(entities);
        assertThat(iterations.get()).isEqualTo(1);
        assertThat(handler.saveBatches).containsExactly(513);
        assertThat(entities).extracting(MongoEntity::getDeletedAt).doesNotContainNull().containsOnly(entities.getFirst().getDeletedAt());
    }

    @Test
    void softDeleteShouldProcessDuplicateNewEntityOnceAcrossInsertBatchBoundary() {

        List<BatchMongoEntity> input = new ArrayList<>(
                IntStream.range(0, 256).mapToObj(i -> new BatchMongoEntity()).toList());
        BatchMongoEntity repeated = input.getFirst();
        input.add(repeated);
        handler.callback = new MongoBaseEntityCallback();
        handler.foundEntities = input;
        CountingQuery query = new CountingQuery();
        query.setId(42L);

        assertThat(repository.delete(query)).isEqualTo(256);

        assertThat(handler.saveBatches).containsExactly(256);
        assertThat(handler.inserts).extracting(List::size).containsExactly(256);
        assertThat(handler.saved).isEmpty();
        // New-entity callbacks retain their existing behavior of resetting deletion metadata.
        assertThat(repeated.getDeletedAt()).isNull();
        assertThat(repeated.isNew()).isFalse();
    }

    @Test
    void deleteByIdsShouldKeepNullSkippingAndEntitySaveSemantics() {

        BatchMongoEntity existing = persisted(2L);
        handler.found = existing;

        repository.deleteAllById(Arrays.asList(null, 1L, 2L));

        assertThat(handler.loadedIds).containsExactly(1L, 2L);
        assertThat(handler.saved).containsExactly(existing);
    }

    @Test
    void loadWithoutQueryShouldResolveEntityThroughGenericRepositoryInterface() {

        repository.load(null);

        assertThat(handler.predicate.toString()).isEqualTo("batchMongoEntity.deletedAt is null");
    }

    @Test
    void deleteShouldAssembleBusinessConditionsOnce() {

        CountingQuery query = new CountingQuery();
        query.setId(42L);
        handler.foundEntities = List.of(persisted(42L));

        assertThat(repository.delete(query)).isEqualTo(1L);

        assertThat(query.logicReads).isEqualTo(1);
        assertThat(handler.predicate.toString()).contains("batchMongoEntity.deletedAt is null", "batchMongoEntity.id = 42");
    }

    @Test
    void externalConditionsShouldContinueToOverrideSelfConditions() {

        CountingQuery query = new CountingQuery();
        query.setId(1L);
        CountingQuery external = new CountingQuery();
        external.setId(2L);
        query.external(external);

        repository.load(query);

        assertThat(handler.predicate.toString()).contains("batchMongoEntity.id = 2").doesNotContain("id = 1");
    }

    @Test
    void onlyDeletedDeleteShouldReturnZeroWithoutPersistence() {

        CountingQuery query = new CountingQuery();
        query.setId(42L);

        assertThat(repository.onlyDeleted().delete(query)).isZero();
        assertThat(handler.predicate).isNull();
        assertThat(handler.saved).isEmpty();
    }

    @Test
    void onlyDeletedDeleteShouldStillRejectEmptyBusinessConditions() {

        assertThatThrownBy(() -> repository.onlyDeleted().delete(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("批量删除必须指定业务条件");
    }

    private static BatchMongoEntity persisted(long id) {

        BatchMongoEntity entity = new BatchMongoEntity();
        entity.setId(id);
        entity.setCreatedAt(LocalDateTime.of(2020, 1, 1, 0, 0));
        return entity;
    }

    interface GenericRepository<E extends MongoEntity> extends BaseRepository<E> {
    }

    interface TestRepository extends GenericRepository<BatchMongoEntity> {
    }

    static class CountingQuery extends DslQuery<BatchMongoEntity> {

        @ConditionIgnore
        int logicReads;

        @Override
        public QueryWhere<BatchMongoEntity> where() {

            logicReads++;
            return super.where();
        }
    }

    private static class CapturingHandler implements InvocationHandler {

        private final List<List<?>> inserts = new ArrayList<>();
        private final List<Object> saved = new ArrayList<>();
        private final List<Integer> saveBatches = new ArrayList<>();
        private final List<Long> loadedIds = new ArrayList<>();
        private Iterable<BatchMongoEntity> foundEntities = List.of();
        private BatchMongoEntity found;
        private Predicate predicate;
        private MongoBaseEntityCallback callback;

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {

            if (method.isDefault()) {
                if (method.getName().equals("saveAll") && args[0] instanceof List<?> batch) {
                    saveBatches.add(batch.size());
                }
                return MethodHandles.privateLookupIn(method.getDeclaringClass(), MethodHandles.lookup())
                        .unreflectSpecial(method, method.getDeclaringClass()).bindTo(proxy)
                        .invokeWithArguments(args == null ? new Object[0] : args);
            }
            return switch (method.getName()) {
                case "insert" -> {
                    List<Object> batch = new ArrayList<>();
                    ((Iterable<?>) args[0]).forEach(batch::add);
                    if (callback != null) {
                        batch.forEach(entity -> callback.onBeforeConvert((MongoEntity) entity, "test-entities"));
                    }
                    inserts.add(batch);
                    yield batch;
                }
                case "save" -> {
                    if (callback != null) {
                        callback.onBeforeConvert((MongoEntity) args[0], "test-entities");
                    }
                    saved.add(args[0]);
                    yield args[0];
                }
                case "findById" -> {
                    loadedIds.add((Long) args[0]);
                    yield found != null && found.getId().equals(args[0]) ? Optional.of(found) : Optional.empty();
                }
                case "findAll" -> {
                    predicate = (Predicate) args[0];
                    yield foundEntities;
                }
                case "findBy" -> {
                    predicate = (Predicate) args[0];
                    yield Optional.empty();
                }
                default -> throw new UnsupportedOperationException("unexpected call: " + method.getName());
            };
        }
    }
}

class BatchMongoEntity extends MongoEntity {
}

class QBatchMongoEntity extends EntityPathBase<BatchMongoEntity> {

    public static final QBatchMongoEntity batchMongoEntity = new QBatchMongoEntity();

    QBatchMongoEntity() {

        super(BatchMongoEntity.class, "batchMongoEntity");
    }
}
