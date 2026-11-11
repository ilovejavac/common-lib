package com.dev.lib.storage.domain.model;

import java.time.Instant;

/**
 * A client-side download request signed for one object.
 */
public record PresignedDownload(
        String method,
        String url,
        Instant expiresAt
) {
}
