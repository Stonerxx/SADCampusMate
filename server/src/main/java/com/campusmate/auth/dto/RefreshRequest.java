package com.campusmate.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 刷新/登出请求：携带 refreshToken。
 */
public record RefreshRequest(
        @NotBlank(message = "refreshToken 不能为空")
        String refreshToken) {
}
