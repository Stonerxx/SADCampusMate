package com.campusmate.common.api;

import com.campusmate.common.error.ErrorCode;
import org.slf4j.MDC;

/**
 * 统一响应包装（03-api-permissions-events.md §1）：
 * { "code": "OK", "message": "success", "data": {}, "traceId": "..." }
 */
public record ApiResponse<T>(String code, String message, T data, String traceId) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(ErrorCode.OK.code(), ErrorCode.OK.defaultMessage(), data, currentTraceId());
    }

    public static ApiResponse<Void> ok() {
        return ok(null);
    }

    public static <T> ApiResponse<T> error(ErrorCode code, String message) {
        return new ApiResponse<>(code.code(), message == null ? code.defaultMessage() : message, null, currentTraceId());
    }

    private static String currentTraceId() {
        String traceId = MDC.get("traceId");
        return traceId == null ? "-" : traceId;
    }
}
