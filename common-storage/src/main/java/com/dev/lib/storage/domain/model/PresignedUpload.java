package com.dev.lib.storage.domain.model;

import java.time.Instant;
import java.util.Map;

/**
 * A client-side upload request signed for one object.
 */
public record PresignedUpload(
        String method,
        String url,
        Map<String, String> headers,
        Instant expiresAt
) {

    public PresignedUpload {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
