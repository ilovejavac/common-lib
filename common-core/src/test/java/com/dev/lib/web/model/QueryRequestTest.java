package com.dev.lib.web.model;

import com.dev.lib.util.Jsons;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import tools.jackson.core.type.TypeReference;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class QueryRequestTest {

    @Test
    void shouldParseEmptyQueryWithDefaultPagination() {

        QueryRequest<QueryDoc> request = Jsons.parse("{\"query\":{}}", new TypeReference<>() {
        });

        assertThat(request.getQuery()).isInstanceOf(QueryDoc.class);
        assertThat(request.getQuery().documentName).isNull();
        assertThat(request.getPage()).isEqualTo(1);
        assertThat(request.getSize()).isEqualTo(20);
    }

    @Test
    void shouldParseQueryWithOrderBy() {

        QueryRequest<QueryDoc> request = Jsons.parse("""
                {"query":{"document_name":"report"},"orderBy":[{"property":"documentName","direction":"DESC"}]}
                """, new TypeReference<>() {
        });

        assertThat(request.getQuery().documentName).isEqualTo("report");
        assertThat(request.getOrderBy()).singleElement().satisfies(order -> {
            assertThat(order.getProperty()).isEqualTo("documentName");
            assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);
        });
    }

    @Test
    void toPageableShouldAllowFrontendPageSize1024() {

        QueryRequest<Object> request = new QueryRequest<>();
        request.setQuery(new Object());
        request.setSize(1024);

        assertThat(request.toPageable(Set.of()).getPageSize()).isEqualTo(1024);
    }

    @Test
    void toPageableShouldPreservePageOutsideVisibleRangeForEmptyResult() {

        QueryRequest<Object> request = new QueryRequest<>();
        request.setQuery(new Object());
        request.setPage(65);
        request.setSize(1024);

        Pageable pageable = request.toPageable(Set.of());

        assertThat(pageable.getPageNumber()).isEqualTo(64);
        assertThat(pageable.getPageSize()).isEqualTo(1024);
        assertThat(pageable.getOffset()).isEqualTo(65536);
    }

    static class QueryDoc {

        public String documentName;
    }
}
