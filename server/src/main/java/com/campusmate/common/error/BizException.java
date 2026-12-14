package com.campusmate.common.error;

/**
 * 业务异常：携带错误码 + 可直接展示给用户的消息。
 * 由 GlobalExceptionHandler 统一转成 ApiResponse（CONTRIBUTING §3.1）。
 */
public class BizException extends RuntimeException {

    private final ErrorCode code;

    public BizException(ErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
    }

    public BizException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
