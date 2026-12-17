package com.campusmate.recruit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 提交申请请求（03-api-permissions-events.md §3.3）。reason 过内容安全。
 */
public record CreateApplicationRequest(
        @NotBlank @Size(max = 500) String reason,
        @NotBlank @Size(max = 64) String expectedRole) {
}
