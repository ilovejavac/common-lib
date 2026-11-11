package org.example.commonlib.jpa.cascade;

import com.dev.lib.entity.dsl.Condition;
import com.dev.lib.entity.dsl.DslQuery;
import com.dev.lib.jpa.entity.BaseRepository;
import com.dev.lib.jpa.entity.JpaEntity;
import com.dev.lib.jpa.entity.RepositoryUtils;
import com.querydsl.core.types.dsl.Expressions;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.hibernate.SessionFactory;
import org.hibernate.FlushMode;
import org.hibernate.Session;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.FlushEventListener;
import org.hibernate.event.spi.FlushEntityEventListener;
import org.hibernate.stat.Statistics;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class CascadeSoftDeleteIntegrationTest {

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withUserConfiguration(CascadeSoftDeleteApplication.class)
            .withPropertyValues(
                    "spring.datasource.url=jdbc:h2:mem:cascade_soft_delete;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
                    "spring.datasource.driver-class-name=org.h2.Driver",
                    "spring.datasource.username=sa",
                    "spring.datasource.password=",
                    "spring.jpa.hibernate.ddl-auto=create-drop",
                    "spring.jpa.open-in-view=false",
                    "spring.jpa.show-sql=false",
                    "spring.application.name=cascade-soft-delete-test"
            );

    @Test
    void cascadeDeleteShouldUseOnlyBulkSqlAndSynchronizeOnce() {

        contextRunner.run(context -> {
            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            CascadeParent parent = new CascadeParent();
            CascadeChild child = new CascadeChild();
            parent.addChild(child);
            repository.save(parent);

            Statistics statistics = RepositoryUtils.unwrap(repository).getEntityManagerFactory()
                    .unwrap(SessionFactory.class).getStatistics();
            statistics.setStatisticsEnabled(true);
            AtomicInteger flushes = new AtomicInteger();
            AtomicInteger entityScans = new AtomicInteger();
            EventListenerRegistry listeners = RepositoryUtils.unwrap(repository).getEntityManagerFactory()
                    .unwrap(SessionFactoryImplementor.class).getServiceRegistry().getService(EventListenerRegistry.class);
            listeners.appendListeners(EventType.FLUSH, (FlushEventListener) event -> flushes.incrementAndGet());
            listeners.appendListeners(EventType.FLUSH_ENTITY, (FlushEntityEventListener) event -> entityScans.incrementAndGet());
            context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                EntityManager entityManager = RepositoryUtils.unwrap(repository).getEntityManager();
                CascadeParent managed = entityManager.find(CascadeParent.class, parent.getId());
                entityManager.find(CascadeChild.class, child.getId());
                statistics.clear();
                flushes.set(0);
                entityScans.set(0);
                repository.delete(managed);

                assertThat(statistics.getEntityLoadCount()).isZero();
                assertThat(statistics.getEntityUpdateCount()).isZero();
                assertThat(statistics.getEntityDeleteCount()).isZero();
                assertThat(flushes.get()).isEqualTo(1);
                assertThat(entityScans.get()).isEqualTo(2);
                assertThat(entityManager.getFlushMode()).isEqualTo(FlushModeType.AUTO);
            });
        });
    }

    @Test
    void cascadeDeleteShouldRestoreExactFlushModeWhenStatementFails() {

        contextRunner.run(context -> {
            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                status.setRollbackOnly();
                Session session = RepositoryUtils.unwrap(repository).getEntityManager().unwrap(Session.class);
                session.setHibernateFlushMode(FlushMode.MANUAL);

                assertThatThrownBy(() -> repository.delete(Expressions.booleanTemplate("missingProperty = 1")))
                        .isInstanceOf(RuntimeException.class);
                assertThat(session.getHibernateFlushMode()).isEqualTo(FlushMode.MANUAL);
            });
        });
    }

    @Test
    void cascadeDeleteShouldFlushPendingInsertsBeforeBulkSqlInCommitFlushMode() {

        contextRunner.run(context -> {
            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                EntityManager entityManager = RepositoryUtils.unwrap(repository).getEntityManager();
                entityManager.setFlushMode(FlushModeType.COMMIT);
                CascadeParent parent = new CascadeParent();
                CascadeChild child = new CascadeChild();
                parent.addChild(child);
                repository.save(parent);

                assertThat(repository.delete(new CascadeParentQuery().setBizId(parent.getBizId()))).isEqualTo(1);
                assertThat(queryDeleted(jdbcTemplate, "cascade_parent", parent.getId())).isEqualTo(parent.getId());
                assertThat(queryDeleted(jdbcTemplate, "cascade_child", child.getId())).isEqualTo(child.getId());
                assertThat(entityManager.contains(parent)).isFalse();
                assertThat(entityManager.getFlushMode()).isEqualTo(FlushModeType.COMMIT);
            });
        });
    }

    @Test
    void loadsShouldResolveBusinessFieldsOnce() {

        contextRunner.run(context -> {
            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            CascadeParent parent = repository.save(new CascadeParent());
            CascadeParentQuery query = spy(new CascadeParentQuery().setBizId(parent.getBizId()));

            assertThat(repository.loads(query)).extracting(JpaEntity::getId).containsExactly(parent.getId());
            verify(query, times(1)).getExternalFields();
        });
    }

    @Test
    void deleteShouldReuseTheValidatedBusinessPredicate() {

        contextRunner.run(context -> {
            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            CascadeParent parent = repository.save(new CascadeParent());
            CascadeParentQuery query = spy(new CascadeParentQuery().setBizId(parent.getBizId()));

            assertThat(repository.delete(query)).isEqualTo(1);
            verify(query, times(1)).getExternalFields();
        });
    }

    @Test
    void deleteEntityShouldSoftDeleteOneToManyChildren() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);

            CascadeParent parent = new CascadeParent();
            CascadeChild child = new CascadeChild();
            parent.addChild(child);
            repository.save(parent);

            repository.delete(parent);

            assertThat(repository.load()).isEmpty();
            assertThat(queryDeleted(jdbcTemplate, "cascade_parent", parent.getId())).isEqualTo(parent.getId());
            assertThat(queryDeleted(jdbcTemplate, "cascade_child", child.getId())).isEqualTo(child.getId());
        });
    }

    @Test
    void deleteEntityShouldSoftDeleteOneToOneChild() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            SingleParentRepo repository = context.getBean(SingleParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);

            SingleParent parent = new SingleParent();
            SingleChild child = new SingleChild();
            parent.setChild(child);
            repository.save(parent);

            repository.delete(parent);

            assertThat(repository.load()).isEmpty();
            assertThat(queryDeleted(jdbcTemplate, "single_parent", parent.getId())).isEqualTo(parent.getId());
            assertThat(queryDeleted(jdbcTemplate, "single_child", child.getId())).isEqualTo(child.getId());
        });
    }

    @Test
    void deleteEntityShouldSoftDeleteManyToManyTargetsWithCascadeRemove() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            ManyOwnerRepo ownerRepository = context.getBean(ManyOwnerRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);

            ManyOwner owner = new ManyOwner();
            ManyTag tag = new ManyTag();
            owner.addTag(tag);
            ownerRepository.save(owner);

            ownerRepository.delete(owner);

            assertThat(ownerRepository.load()).isEmpty();
            assertThat(queryDeleted(jdbcTemplate, "cascade_many_owner", owner.getId())).isEqualTo(owner.getId());
            assertThat(queryDeleted(jdbcTemplate, "cascade_many_tag", tag.getId())).isEqualTo(tag.getId());
        });
    }

    @Test
    void deleteByQueryShouldSoftDeleteOnlyMatchingRootsAndTheirChildren() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);

            CascadeParent first = new CascadeParent();
            CascadeChild firstChild = new CascadeChild();
            first.addChild(firstChild);
            repository.save(first);

            CascadeParent second = new CascadeParent();
            CascadeChild secondChild = new CascadeChild();
            second.addChild(secondChild);
            repository.save(second);

            long affected = repository.delete(new CascadeParentQuery().setBizId(first.getBizId()));

            assertThat(affected).isEqualTo(1);
            assertThat(repository.load(new CascadeParentQuery().setBizId(first.getBizId()))).isEmpty();
            assertThat(repository.load(new CascadeParentQuery().setBizId(second.getBizId()))).isPresent();
            assertThat(queryDeleted(jdbcTemplate, "cascade_parent", first.getId())).isEqualTo(first.getId());
            assertThat(queryDeleted(jdbcTemplate, "cascade_child", firstChild.getId())).isEqualTo(firstChild.getId());
            assertThat(queryDeleted(jdbcTemplate, "cascade_child", secondChild.getId())).isZero();
        });
    }

    @Test
    void deleteByQueryShouldRejectMissingBusinessCondition() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);

            assertThatThrownBy(() -> repository.delete((DslQuery<CascadeParent>) null))
                    .isInstanceOf(InvalidDataAccessApiUsageException.class)
                    .hasMessageContaining("业务条件");
            assertThatThrownBy(() -> repository.delete(new CascadeParentQuery()))
                    .isInstanceOf(InvalidDataAccessApiUsageException.class)
                    .hasMessageContaining("业务条件");
        });
    }

    @Test
    void physicalDeleteShouldRemoveSoftDeletedAggregate() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            CascadeParent parent = new CascadeParent();
            CascadeChild child = new CascadeChild();
            parent.addChild(child);
            repository.save(parent);
            repository.delete(parent);

            repository.physicalDelete().deleteById(parent.getId());

            assertThat(countRows(jdbcTemplate, "cascade_parent")).isZero();
            assertThat(countRows(jdbcTemplate, "cascade_child")).isZero();
        });
    }

    @Test
    void physicalDeleteByQueryShouldIncludeActiveAndSoftDeletedRows() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            CascadeParent active = repository.save(new CascadeParent());
            CascadeParent deleted = repository.save(new CascadeParent());
            repository.delete(deleted);

            assertThat(repository.physicalDelete().delete(
                    new CascadeParentQuery().setBizId(active.getBizId())
            )).isEqualTo(1);
            repository.physicalDelete().deleteById(deleted.getId());

            assertThat(countRows(jdbcTemplate, "cascade_parent")).isZero();
        });
    }

    @Test
    void physicalDeleteConvenienceMethodsShouldDeleteRequestedRows() {

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            CascadeParentRepo repository = context.getBean(CascadeParentRepo.class);
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            CascadeParent first = repository.save(new CascadeParent());
            CascadeParent second = repository.save(new CascadeParent());
            CascadeParent third = repository.save(new CascadeParent());
            repository.save(new CascadeParent());

            repository.physicalDelete().delete(first);
            repository.physicalDelete().deleteAll(List.of(second));
            repository.physicalDelete().deleteAllById(List.of(third.getId()));

            assertThat(countRows(jdbcTemplate, "cascade_parent")).isEqualTo(1);
            assertThat(repository.physicalDelete().delete()).isEqualTo(1);
            assertThat(countRows(jdbcTemplate, "cascade_parent")).isZero();
        });
    }

    private static long queryDeleted(JdbcTemplate jdbcTemplate, String tableName, Long id) {

        return jdbcTemplate.queryForObject(
                "select deleted from " + tableName + " where id = ?",
                Long.class,
                id
        );
    }

    private static long countRows(JdbcTemplate jdbcTemplate, String tableName) {

        return jdbcTemplate.queryForObject("select count(*) from " + tableName, Long.class);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class CascadeSoftDeleteApplication {
    }
}

@Entity
class CascadeParent extends JpaEntity {

    @OneToMany(mappedBy = "parent", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<CascadeChild> children = new ArrayList<>();

    void addChild(CascadeChild child) {

        children.add(child);
        child.setParent(this);
    }
}

@Entity
class CascadeChild extends JpaEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    private CascadeParent parent;

    void setParent(CascadeParent parent) {

        this.parent = parent;
    }
}

interface CascadeParentRepo extends BaseRepository<CascadeParent> {
}

class CascadeParentQuery extends DslQuery<CascadeParent> {

    @Condition(field = "bizId")
    private String bizId;

    public CascadeParentQuery setBizId(String bizId) {

        this.bizId = bizId;
        return this;
    }
}

@Entity
class SingleParent extends JpaEntity {

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private SingleChild child;

    void setChild(SingleChild child) {

        this.child = child;
    }
}

@Entity
class SingleChild extends JpaEntity {
}

interface SingleParentRepo extends BaseRepository<SingleParent> {
}

@Entity
@Table(name = "cascade_many_owner")
class ManyOwner extends JpaEntity {

    @ManyToMany(cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @JoinTable(
            name = "cascade_many_owner_tag",
            joinColumns = @JoinColumn(name = "owner_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id")
    )
    private List<ManyTag> tags = new ArrayList<>();

    void addTag(ManyTag tag) {

        tags.add(tag);
        tag.addOwner(this);
    }
}

@Entity
@Table(name = "cascade_many_tag")
class ManyTag extends JpaEntity {

    @ManyToMany(mappedBy = "tags", fetch = FetchType.LAZY)
    private List<ManyOwner> owners = new ArrayList<>();

    void addOwner(ManyOwner owner) {

        owners.add(owner);
    }
}

interface ManyOwnerRepo extends BaseRepository<ManyOwner> {
}
