package com.dev.lib.storage.domain.model;

/**
 * Storage-side metadata for one object.
 */
public record ObjectStat(
        long size,
        String contentType,
        String etag
) {
}
