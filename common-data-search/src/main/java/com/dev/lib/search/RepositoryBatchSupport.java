package com.dev.lib.search;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Single-pass batching shared by bulk writes and multi-get requests. */
final class RepositoryBatchSupport {

    private RepositoryBatchSupport() {
    }

    static <E, V> void forEachBatch(Iterable<E> source, int batchSize,
                                  Function<? super E, ? extends V> mapper,
                                  Consumer<List<V>> consumer) {

        if (source == null) {
            return;
        }
        List<V> batch = new ArrayList<>(batchSize);
        for (E element : source) {
            V value = mapper.apply(element);
            if (value == null) {
                continue;
            }
            batch.add(value);
            if (batch.size() == batchSize) {
                consumer.accept(batch);
                // Request builders may retain this list; never clear a submitted batch.
                batch = new ArrayList<>(batchSize);
            }
        }
        if (!batch.isEmpty()) {
            consumer.accept(batch);
        }
    }
}
