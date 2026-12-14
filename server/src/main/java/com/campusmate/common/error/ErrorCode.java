package com.campusmate.common.error;

/**
 * 错误码（03-api-permissions-events.md §6，契约冻结）。
 * 新增错误码先改文档再实现（CONTRIBUTING §4）。
 */
public enum ErrorCode {

    OK(200, "OK", "success"),

    VALIDATION_ERROR(400, "VALIDATION_ERROR", "参数错误"),
    AUTH_REQUIRED(401, "AUTH_REQUIRED", "请先登录"),
    TOKEN_EXPIRED(401, "TOKEN_EXPIRED", "登录已过期，请重新登录"),
    FORBIDDEN(403, "FORBIDDEN", "无权执行此操作"),
    NOT_FOUND(404, "NOT_FOUND", "资源不存在"),

    CONFLICT(409, "CONFLICT", "操作冲突，请刷新后重试"),
    POST_NOT_RECRUITING(409, "POST_NOT_RECRUITING", "帖子不在招募中"),
    POST_PAUSED(409, "POST_PAUSED", "帖子已暂停"),
    POST_FULL(409, "POST_FULL", "该团队名额已满"),
    POST_DEADLINE_PASSED(409, "POST_DEADLINE_PASSED", "已过申请截止日期"),
    DUPLICATE_APPLICATION(409, "DUPLICATE_APPLICATION", "你已有待处理的申请"),
    DUPLICATE_INVITATION(409, "DUPLICATE_INVITATION", "该学生已有待处理的邀请"),
    PENDING_CONFLICT(409, "PENDING_CONFLICT", "同一帖子不能同时存在待处理申请和邀请"),
    ALREADY_MEMBER(409, "ALREADY_MEMBER", "你已经是该团队成员"),
    INVALID_STATE_TRANSITION(409, "INVALID_STATE_TRANSITION", "当前状态不允许此操作"),

    CONTENT_BLOCKED(422, "CONTENT_BLOCKED", "内容未通过审核，请修改后重试"),
    RATE_LIMITED(429, "RATE_LIMITED", "操作太频繁，请稍后再试"),

    WECHAT_API_ERROR(502, "WECHAT_API_ERROR", "微信服务暂时不可用"),
    LLM_UNAVAILABLE(503, "LLM_UNAVAILABLE", "AI 服务暂时不可用"),

    INTERNAL_ERROR(500, "INTERNAL_ERROR", "服务器开小差了，请稍后再试");

    private final int httpStatus;
    private final String code;
    private final String defaultMessage;

    ErrorCode(int httpStatus, String code, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
