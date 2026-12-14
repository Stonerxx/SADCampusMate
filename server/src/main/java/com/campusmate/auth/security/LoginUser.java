package com.campusmate.auth.security;

import com.campusmate.user.enums.UserRole;

/**
 * 认证主体：JWT 解析结果（userId + role），不携带 openid。
 */
public record LoginUser(long userId, UserRole role) {
}
