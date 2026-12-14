package com.campusmate.auth.dto;

import com.campusmate.user.dto.MeDTO;

/**
 * 登录/刷新响应（03-api-permissions-events.md §3.1）。
 */
public record LoginResponse(
        String accessToken,
        String refreshToken,
        long expiresIn,
        MeDTO user) {
}
