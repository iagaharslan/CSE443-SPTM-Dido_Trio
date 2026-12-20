package edu.gtu.sptm.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/**
 * Uniform JSON error body. {@code fieldErrors} lets the Task Form highlight the
 * missing fields while keeping the entered data (FR-13, UC-5 alt. flow 6a).
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(
        Instant timestamp,
        int status,
        ErrorCode code,
        String message,
        String path,
        Map<String, String> fieldErrors) {

    public static ApiError of(ErrorCode code, String message, String path, Map<String, String> fieldErrors) {
        return new ApiError(Instant.now(), code.status().value(), code, message, path, fieldErrors);
    }
}
