package com.campusmate.recruit.dto;

import java.time.LocalDateTime;

/**
 * 「我发出的申请」视图（/me/applications），带帖子上下文。
 */
public record MyApplicationDTO(
        long id,
        long teamPostId,
        String teamPostTitle,
        String reason,
        String expectedRole,
        String status,
        LocalDateTime createdAt) {
}
