package com.bebone.common;

import java.time.OffsetDateTime;
import java.util.Map;

public record ApiError(
    String code,
    String message,
    Map<String, String> fields,
    String correlationId,
    OffsetDateTime timestamp
) {
    public static ApiError of(String code, String message, String correlationId) {
        return new ApiError(code, message, Map.of(), correlationId, OffsetDateTime.now(java.time.ZoneOffset.UTC));
    }

    public static ApiError of(String code, String message, Map<String, String> fields, String correlationId) {
        return new ApiError(code, message, fields, correlationId, OffsetDateTime.now(java.time.ZoneOffset.UTC));
    }
}
