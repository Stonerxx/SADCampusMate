package com.campusmate.recruit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 发出邀请请求（03-api-permissions-events.md §2.3）。
 * seekPostId 是被邀请人的求组帖（D19：同课程、开关开启）；message 过内容安全。
 */
public record CreateInvitationRequest(
        @NotNull Long seekPostId,
        @NotBlank @Size(max = 64) String role,
        @Size(max = 500) String message) {
}
