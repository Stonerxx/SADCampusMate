package com.campusmate.post.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/**
 * 招募帖 PATCH（03-api-permissions-events.md §2.3）：首版只允许延长有效期（BR-5）。
 * 编辑其它字段走暂停 + 重新发布；改内容需要新帖（状态机语义）。
 */
public record PatchTeamPostRequest(
        @NotNull LocalDateTime expiresAt) {
}
