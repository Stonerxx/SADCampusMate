package com.campusmate.ai.dto;

import jakarta.validation.constraints.NotNull;

/**
 * AI 推荐理由请求（03 §2.6 / §8.4）：
 * 与详情页同口径——seekPostId 不传时按个人资料做简化匹配；
 * seekPostId 必须是当前用户的求组帖（服务端校验归属）。
 */
public record MatchReasonRequest(
        @NotNull(message = "teamPostId: 招募帖 ID 不能为空")
        Long teamPostId,
        Long seekPostId) {
}
