package com.campusmate.post.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 求组帖 PATCH：编辑内容/调整有效期/开关（03-api-permissions-events.md §2.4）。
 * 全字段可选，传了才更新；expiresAt 只能设在未来。
 */
public record PatchSeekPostRequest(
        @Size(max = 100) String title,
        @Size(max = 2000) String intro,
        @Size(max = 64) String expectedRole,
        @Size(max = 20) List<String> skills,
        @Size(min = 1, max = 21) List<String> timeSlots,
        Boolean acceptInvitation,
        LocalDateTime expiresAt) {
}
