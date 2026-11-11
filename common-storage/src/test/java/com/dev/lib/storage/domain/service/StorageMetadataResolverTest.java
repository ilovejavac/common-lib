package com.dev.lib.storage.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StorageMetadataResolverTest {

    @Test
    void shouldResolveContentTypeAndCategoryFromObjectKey() {

        assertThat(StorageMetadataResolver.resolveContentType("docs/report.pdf", null))
                .isEqualTo("application/pdf");
        assertThat(StorageMetadataResolver.resolveCategory("application/pdf"))
                .isEqualTo("document");
        assertThat(StorageMetadataResolver.resolveCategory("image/png"))
                .isEqualTo("image");
        assertThat(StorageMetadataResolver.resolveCategory("application/octet-stream"))
                .isEqualTo("other");
    }

    @Test
    void shouldPreferProvidedContentType() {

        assertThat(StorageMetadataResolver.resolveContentType("file.bin", "image/png"))
                .isEqualTo("image/png");
    }
}
