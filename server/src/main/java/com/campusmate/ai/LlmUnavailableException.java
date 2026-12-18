package com.campusmate.ai;

/**
 * LLM 不可用（配置缺失 / 超时 / 非 2xx / 响应解析失败）。
 * 推荐理由降级模板文案；润色无模板可降，抛 503 LLM_UNAVAILABLE（AI-LAT-3）。
 */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message) {
        super(message);
    }

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
