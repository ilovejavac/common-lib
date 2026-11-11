package org.example.commonlib.jpa.batch;

import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.jpa.entity.BaseRepository;
import com.dev.lib.jpa.entity.JpaEntity;
import com.dev.lib.jpa.entity.RepositoryUtils;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SaveAllPersistenceContextIntegrationTest {

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withUserConfiguration(BatchSaveApplication.class)
            .withPropertyValues(
                    "spring.datasource.url=jdbc:h2:mem:batch_save_context;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
                    "spring.datasource.driver-class-name=org.h2.Driver",
                    "spring.datasource.username=sa",
                    "spring.datasource.password=",
                    "spring.jpa.hibernate.ddl-auto=create-drop",
                    "spring.jpa.open-in-view=false",
                    "spring.jpa.properties.hibernate.jdbc.batch_size=2",
                    "spring.application.name=batch-save-context-test"
            );

    @Test
    void saveAllShouldNotDetachUnrelatedManagedEntitiesInOuterTransaction() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            BatchThingRepo repo = context.getBean(BatchThingRepo.class);
            EntityManager entityManager = RepositoryUtils.unwrap(repo).getEntityManager();
            TransactionTemplate transactionTemplate = context.getBean(TransactionTemplate.class);
            AtomicLong trackedId = new AtomicLong();

            transactionTemplate.executeWithoutResult(status -> {
                BatchThing tracked = repo.save(new BatchThing("before"));
                trackedId.set(tracked.getId());

                tracked.setName("flushed-before-save-all");
                repo.saveAll(List.of(
                        new BatchThing("batch-1"), new BatchThing("batch-2"),
                        new BatchThing("batch-3"), new BatchThing("batch-4"), new BatchThing("batch-5")
                ));
                assertThat(entityManager.contains(tracked)).isTrue();
                tracked.setName("changed-after-save-all");
            });

            assertThat(repo.load(new BatchThingQuery().setId(trackedId.get())))
                    .map(BatchThing::getName)
                    .contains("changed-after-save-all");
        });
    }

    @Test
    void saveAllShouldFlushAndDetachEachBatchWhileTraversingInputOnce() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            BatchThingRepo repo = context.getBean(BatchThingRepo.class);
            EntityManager entityManager = RepositoryUtils.unwrap(repo).getEntityManager();
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            TransactionTemplate transactionTemplate = context.getBean(TransactionTemplate.class);
            List<BatchThing> input = List.of(
                    new BatchThing("first"), new BatchThing("second"), new BatchThing("third"),
                    new BatchThing("fourth"), new BatchThing("tail")
            );
            AtomicInteger traversals = new AtomicInteger();
            Iterable<BatchThing> entities = () -> {
                assertThat(traversals.incrementAndGet()).isEqualTo(1);
                return new Iterator<>() {
                    private int index;

                    @Override
                    public boolean hasNext() {

                        return index < input.size();
                    }

                    @Override
                    public BatchThing next() {

                        if (index > 0 && index % 2 == 0) {
                            assertThat(countRows(jdbcTemplate)).isEqualTo(index);
                            assertThat(input.subList(0, index))
                                    .allSatisfy(entity -> assertThat(entityManager.contains(entity)).isFalse());
                        }
                        return input.get(index++);
                    }
                };
            };

            transactionTemplate.executeWithoutResult(status -> {
                List<BatchThing> saved = repo.saveAll(entities);

                assertThat(saved).containsExactlyElementsOf(input);
                assertThat(saved).extracting(BatchThing::getName)
                        .containsExactly("first", "second", "third", "fourth", "tail");
                assertThat(saved).allSatisfy(entity -> {
                    assertThat(entity.getId()).isNotNull();
                    assertThat(entityManager.contains(entity)).isFalse();
                });
                assertThat(countRows(jdbcTemplate)).isEqualTo(5);
            });
            assertThat(traversals).hasValue(1);
            assertThat(repo.count()).isEqualTo(5);
        });
    }

    @Test
    void saveAllShouldMergeDetachedEntitiesAndReturnSavedInstancesInInputOrder() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            BatchThingRepo repo = context.getBean(BatchThingRepo.class);
            EntityManager entityManager = RepositoryUtils.unwrap(repo).getEntityManager();
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            TransactionTemplate transactionTemplate = context.getBean(TransactionTemplate.class);
            BatchThing first = repo.save(new BatchThing("before-first"));
            BatchThing second = repo.save(new BatchThing("before-second"));
            first.setName("updated-first");
            second.setName("updated-second");
            List<BatchThing> input = List.of(second, new BatchThing("inserted"), first);

            transactionTemplate.executeWithoutResult(status -> {
                List<BatchThing> saved = repo.saveAll(input);

                assertThat(saved).extracting(BatchThing::getName)
                        .containsExactly("updated-second", "inserted", "updated-first");
                assertThat(saved.get(0)).isNotSameAs(second);
                assertThat(saved.get(2)).isNotSameAs(first);
                assertThat(saved).allSatisfy(entity -> assertThat(entityManager.contains(entity)).isFalse());
                assertThat(jdbcTemplate.queryForList("select name from batch_thing order by name", String.class))
                        .containsExactly("inserted", "updated-first", "updated-second");
            });
        });
    }

    @Test
    void saveAllShouldAcceptEmptyInputWithoutFlushingUnrelatedChanges() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            BatchThingRepo repo = context.getBean(BatchThingRepo.class);
            EntityManager entityManager = RepositoryUtils.unwrap(repo).getEntityManager();
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            TransactionTemplate transactionTemplate = context.getBean(TransactionTemplate.class);
            BatchThing existing = repo.save(new BatchThing("before"));

            transactionTemplate.executeWithoutResult(status -> {
                BatchThing tracked = repo.load(new BatchThingQuery().setId(existing.getId())).orElseThrow();
                tracked.setName("after");

                assertThat(repo.saveAll(List.<BatchThing>of())).isEmpty();

                assertThat(entityManager.contains(tracked)).isTrue();
                assertThat(jdbcTemplate.queryForObject("select name from batch_thing where id = ?", String.class, tracked.getId()))
                        .isEqualTo("before");
            });
            assertThat(repo.load(new BatchThingQuery().setId(existing.getId())))
                    .map(BatchThing::getName).contains("after");
        });
    }

    @Test
    void saveAllShouldRollBackFlushedBatchesWhenLaterInputIsInvalid() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            BatchThingRepo repo = context.getBean(BatchThingRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);

            assertThatThrownBy(() -> repo.saveAll(Arrays.asList(
                    new BatchThing("first"), new BatchThing("second"), null
            )))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("entities must not contain null");

            assertThat(countRows(jdbcTemplate)).isZero();
        });
    }

    private static long countRows(JdbcTemplate jdbcTemplate) {

        return jdbcTemplate.queryForObject("select count(*) from batch_thing", Long.class);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class BatchSaveApplication {
    }
}

@Entity
class BatchThing extends JpaEntity {

    private String name;

    public BatchThing() {
    }

    BatchThing(String name) {

        this.name = name;
    }

    String getName() {

        return name;
    }

    void setName(String name) {

        this.name = name;
    }
}

class BatchThingQuery extends DslQuery<BatchThing> {
}

interface BatchThingRepo extends BaseRepository<BatchThing> {
}
