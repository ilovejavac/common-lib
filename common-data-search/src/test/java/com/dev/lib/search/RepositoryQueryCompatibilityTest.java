package com.dev.lib.search;

import com.dev.lib.entity.dsl.DslQuery;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.query_dsl.Query;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RepositoryQueryCompatibilityTest {

    private final TestRepository repository = new TestRepository();

    @Test
    void deleteResolvesFieldsOnceForTheGuardAndTheExecutedQuery() {

        TestQuery query = spy(new TestQuery());
        query.setBizId("self");
        TestQuery external = new TestQuery();
        external.setBizId("external");
        query.external(external);

        assertThat(repository.delete(query)).isEqualTo(3);

        assertThat(repository.query.term().field()).isEqualTo("bizId.keyword");
        assertThat(repository.query.term().value().stringValue()).isEqualTo("external");
        verify(query, times(1)).getExternalFields();
    }

    @Test
    void queryValuesAreResolvedAgainForEachInvocation() {

        TestQuery query = new TestQuery();
        query.setBizId("first");
        repository.load(query);
        assertThat(repository.query.term().value().stringValue()).isEqualTo("first");

        query.setBizId("second");
        repository.load(query);
        assertThat(repository.query.term().value().stringValue()).isEqualTo("second");
    }

    @Test
    void nativeExtraConditionsRemainCombinedAndNullExtrasAreIgnored() {

        TestQuery query = new TestQuery();
        query.setBizId("business");
        Query extra = Query.of(q -> q.term(t -> t.field("tenantId").value(v -> v.stringValue("tenant"))));

        repository.load(query, null, extra);

        assertThat(repository.query.bool().must()).hasSize(2);
        assertThat(repository.query.bool().must().getLast()).isSameAs(extra);
        repository.load(null, (Query[]) null);
        assertThat(repository.query.isMatchAll()).isTrue();
        assertThat(repository.delete(null, null, extra)).isEqualTo(3);
        assertThat(repository.query).isSameAs(extra);
    }

    @Test
    void nullExtrasDoNotBypassTheDeleteGuard() {

        assertThatThrownBy(() -> repository.delete(new TestQuery(), (Query) null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("批量删除必须指定业务条件");
        assertThat(repository.query).isNull();
    }

    static class TestEntity extends SearchEntity { }

    static class TestQuery extends DslQuery<TestEntity> { }

    static class TestRepository extends BaseRepository<TestEntity> {

        private Query query;

        @Override
        public Optional<TestEntity> findOne(Query query) {
            this.query = query;
            return Optional.empty();
        }

        @Override
        public long delete(Query query) {
            this.query = query;
            return 3;
        }
    }
}
