package com.dev.lib.storage.domain.service;

import com.dev.lib.storage.data.SysFile;
import org.springframework.util.StringUtils;

import java.net.URLConnection;
import java.util.Locale;

/**
 * Resolves non-null storage metadata from the object key and optional caller values.
 */
public final class StorageMetadataResolver {

    public static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";

    public static final String DEFAULT_CATEGORY = "other";

    private StorageMetadataResolver() {
    }

    public static String resolveContentType(String objectKey, String provided) {
        if (StringUtils.hasText(provided)) {
            return provided;
        }
        if (StringUtils.hasText(objectKey)) {
            String guessed = URLConnection.guessContentTypeFromName(objectKey);
            if (StringUtils.hasText(guessed)) {
                return guessed;
            }
        }
        return DEFAULT_CONTENT_TYPE;
    }

    public static String resolveCategory(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return DEFAULT_CATEGORY;
        }

        String type = contentType.toLowerCase(Locale.ROOT);
        if (type.startsWith("image/")) {
            return "image";
        }
        if (type.startsWith("video/")) {
            return "video";
        }
        if (type.startsWith("audio/")) {
            return "audio";
        }
        if (type.startsWith("text/")
                || type.contains("pdf")
                || type.contains("word")
                || type.contains("document")
                || type.contains("excel")
                || type.contains("spreadsheet")
                || type.contains("presentation")
                || type.contains("json")
                || type.contains("xml")) {
            return "document";
        }
        return DEFAULT_CATEGORY;
    }

    public static void applyDefaults(SysFile file) {
        String contentType = resolveContentType(file.getObjectKey(), file.getContentType());
        if (!StringUtils.hasText(file.getContentType())) {
            file.setContentType(contentType);
        }
        if (!StringUtils.hasText(file.getCategory())) {
            file.setCategory(resolveCategory(contentType));
        }
    }
}
