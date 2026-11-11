package com.dev.lib.search;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.MgetRequest;
import org.opensearch.client.opensearch.core.MgetResponse;
import org.opensearch.client.opensearch.core.bulk.OperationType;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;
import org.opensearch.client.transport.OpenSearchTransport;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BaseRepositoryBatchTest {

    private final TestRepository repository = new TestRepository();
    private final OpenSearchTransport transport = mock(OpenSearchTransport.class);
    private final List<BulkRequest> bulkRequests = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {

        repository.client = new OpenSearchClient(transport);
        when(transport.performRequest(any(BulkRequest.class), any(), isNull())).thenAnswer(invocation -> {
            bulkRequests.add(snapshot(invocation.getArgument(0)));
            return BulkResponse.of(b -> b.errors(false).took(1).items(List.of()));
        });
    }

    @Test
    void saveAllKeepsEntityOrderLifecycleHooksAndFixedBatchBoundaries() {

        List<TestEntity> entities = IntStream.range(0, 513).mapToObj(i -> entity("id-" + i)).toList();
        entities.getFirst().setCreatedAt(null);

        assertThat(repository.saveAll(entities)).isSameAs(entities);

        assertThat(bulkRequests).extracting(r -> r.operations().size()).containsExactly(256, 256, 1);
        assertThat(bulkRequests).allSatisfy(r -> assertThat(r.refresh()).isEqualTo(Refresh.WaitFor));
        assertThat(bulkRequests.stream().flatMap(r -> r.operations().stream()).map(op -> op.index().id()))
                .containsExactlyElementsOf(entities.stream().map(SearchEntity::getBizId).toList());
        assertThat(repository.persisted).containsExactly(entities.getFirst());
        assertThat(repository.updated).containsExactlyElementsOf(entities.subList(1, entities.size()));
    }

    @Test
    void deleteAllByIdSkipsNullIdsAndDoesNotEmitEmptyTrailingBatch() {

        List<String> ids = new ArrayList<>(IntStream.range(0, 512).mapToObj(i -> "id-" + i).toList());
        ids.add(0, null);
        ids.add(null);

        repository.deleteAllById(ids);

        assertThat(bulkRequests).extracting(r -> r.operations().size()).containsExactly(256, 256);
        assertThat(bulkRequests.stream().flatMap(r -> r.operations().stream()).map(op -> op.delete().id()))
                .containsExactlyElementsOf(ids.stream().filter(java.util.Objects::nonNull).toList());
    }

    @Test
    void entityDeletionReadsInputOnceAndPreservesBatchOrder() {

        TrackingIterable<TestEntity> entities = new TrackingIterable<>(
                IntStream.range(0, 513).mapToObj(i -> entity("id-" + i)).toList());

        repository.deleteAll(entities);

        assertThat(entities.iteratorCalls).isEqualTo(1);
        assertThat(entities.consumed).isEqualTo(513);
        assertThat(bulkRequests).extracting(r -> r.operations().size()).containsExactly(256, 256, 1);
        assertThat(bulkRequests.stream().flatMap(r -> r.operations().stream()).map(op -> op.delete().id()))
                .containsExactlyElementsOf(entities.values.stream().map(SearchEntity::getBizId).toList());
    }

    @Test
    void entityDeletionRejectsANullAfterTheFirstBatchBeforeSendingAnyRequest() {

        List<TestEntity> entities = new ArrayList<>(
                IntStream.range(0, 256).mapToObj(i -> entity("id-" + i)).toList());
        entities.add(null);

        assertThatThrownBy(() -> repository.deleteAll(entities)).isInstanceOf(NullPointerException.class);

        assertThat(bulkRequests).isEmpty();
    }

    @Test
    void entityDeletionDelegatesOnlyNonNullIdsWhenThereAreCandidates() {

        List<List<String>> delegatedIds = new ArrayList<>();
        TestRepository customRepository = new TestRepository() {
            @Override
            public void deleteAllById(Iterable<? extends String> ids) {
                List<String> batch = new ArrayList<>();
                ids.forEach(batch::add);
                delegatedIds.add(batch);
            }
        };

        customRepository.deleteAll(List.of());
        customRepository.deleteAll(List.of(entity(null)));
        customRepository.deleteAll(List.of(entity("first"), entity(null), entity("second")));

        assertThat(delegatedIds).containsExactly(List.of("first", "second"));
    }

    @Test
    void findAllByIdStreamsBoundedRequestsAndKeepsResultOrder() throws IOException {

        TrackingIterable<String> ids = new TrackingIterable<>(
                IntStream.range(0, 513).mapToObj(i -> "id-" + i).toList());
        List<MgetRequest> requests = new ArrayList<>();
        List<Integer> consumedAtRequest = new ArrayList<>();
        when(transport.performRequest(any(MgetRequest.class), any(), isNull())).thenAnswer(invocation -> {
            MgetRequest request = invocation.getArgument(0);
            requests.add(request);
            consumedAtRequest.add(ids.consumed);
            return found(request.ids());
        });

        List<TestEntity> result = repository.findAllById(ids);

        assertThat(requests).extracting(r -> r.ids().size()).containsExactly(256, 256, 1);
        assertThat(consumedAtRequest).containsExactly(256, 512, 513);
        assertThat(result).extracting(SearchEntity::getBizId).containsExactlyElementsOf(ids.values);
    }

    @Test
    void findAllByIdRetainsDuplicatesNullConversionAndMissingDocumentFiltering() throws IOException {

        when(transport.performRequest(any(MgetRequest.class), any(), isNull())).thenAnswer(invocation -> {
            MgetRequest request = invocation.getArgument(0);
            assertThat(request.ids()).containsExactly("same", "null", "same", "missing", "no-source");
            return new MgetResponse.Builder<TestEntity>().docs(request.ids().stream()
                    .map(id -> MultiGetResponseItem.<TestEntity>of(d -> d.result(r -> r
                            .index("test-entities").id(id).found(!id.equals("missing"))
                            .source(id.equals("no-source") ? null : entity(id)))))
                    .toList()).build();
        });

        assertThat(repository.findAllById(Arrays.asList("same", null, "same", "missing", "no-source")))
                .extracting(SearchEntity::getBizId).containsExactly("same", "null", "same");
    }

    @Test
    void findAllByIdStopsConsumingInputWhenABatchFails() throws IOException {

        TrackingIterable<String> ids = new TrackingIterable<>(
                IntStream.range(0, 513).mapToObj(i -> "id-" + i).toList());
        List<Integer> consumedAtRequest = new ArrayList<>();
        when(transport.performRequest(any(MgetRequest.class), any(), isNull())).thenAnswer(invocation -> {
            MgetRequest request = invocation.getArgument(0);
            consumedAtRequest.add(ids.consumed);
            if (consumedAtRequest.size() == 2) {
                throw new IOException("search unavailable");
            }
            return found(request.ids());
        });

        assertThatThrownBy(() -> repository.findAllById(ids))
                .hasMessage("批量查询失败")
                .hasCauseInstanceOf(IOException.class);
        assertThat(consumedAtRequest).containsExactly(256, 512);
        assertThat(ids.consumed).isEqualTo(512);
    }

    @Test
    void bulkFailureStopsBeforePreparingTheNextBatch() throws IOException {

        when(transport.performRequest(any(BulkRequest.class), any(), isNull())).thenAnswer(invocation -> {
            bulkRequests.add(snapshot(invocation.getArgument(0)));
            return BulkResponse.of(b -> b.errors(true).took(1).items(i -> i
                    .operationType(OperationType.Index).index("test-entities").id("id-0").status(400)
                    .error(e -> e.type("mapper_parsing_exception").reason("invalid document"))));
        });
        List<TestEntity> entities = IntStream.range(0, 513).mapToObj(i -> entity("id-" + i)).toList();

        assertThatThrownBy(() -> repository.saveAll(entities))
                .hasMessageContaining("id=id-0").hasMessageContaining("invalid document");

        assertThat(bulkRequests).hasSize(1);
        assertThat(repository.updated).hasSize(256);
    }

    @Test
    void emptyBatchInputsDoNotSendRequests() {

        assertThat(repository.saveAll(null)).isEmpty();
        assertThat(repository.findAllById(null)).isEmpty();
        assertThat(repository.findAllById(List.of())).isEmpty();
        repository.deleteAllById(null);
        repository.deleteAllById(Arrays.asList(null, null));
        repository.deleteAll(List.of());

        assertThat(bulkRequests).isEmpty();
    }

    private static BulkRequest snapshot(BulkRequest request) {

        return BulkRequest.of(b -> b.operations(new ArrayList<>(request.operations())).refresh(request.refresh()));
    }

    private static MgetResponse<TestEntity> found(List<String> ids) {

        return new MgetResponse.Builder<TestEntity>().docs(ids.stream()
                .map(id -> MultiGetResponseItem.<TestEntity>of(d -> d.result(r -> r
                        .index("test-entities").id(id).found(true).source(entity(id)))))
                .toList()).build();
    }

    private static TestEntity entity(String id) {

        TestEntity entity = new TestEntity();
        entity.setBizId(id);
        entity.setCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        return entity;
    }

    private static class TrackingIterable<E> implements Iterable<E> {

        private final List<E> values;
        private int consumed;
        private int iteratorCalls;

        private TrackingIterable(List<E> values) {
            this.values = values;
        }

        @Override
        public Iterator<E> iterator() {
            iteratorCalls++;
            Iterator<E> iterator = values.iterator();
            return new Iterator<>() {
                public boolean hasNext() { return iterator.hasNext(); }
                public E next() { consumed++; return iterator.next(); }
            };
        }
    }

    @SearchIndex("test-entities")
    static class TestEntity extends SearchEntity { }

    static class TestRepository extends BaseRepository<TestEntity> {

        private final List<TestEntity> persisted = new ArrayList<>();
        private final List<TestEntity> updated = new ArrayList<>();

        @Override
        protected Refresh refresh() { return Refresh.WaitFor; }

        @Override
        protected void prePersist(TestEntity entity) { persisted.add(entity); }

        @Override
        protected void preUpdate(TestEntity entity) { updated.add(entity); }
    }
}
