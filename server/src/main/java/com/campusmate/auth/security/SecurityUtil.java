package com.campusmate.auth.security;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.user.enums.UserRole;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 从 SecurityContext 取当前登录用户。
 */
public final class SecurityUtil {

    private SecurityUtil() {
    }

    public static LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser loginUser) {
            return loginUser;
        }
        throw new BizException(ErrorCode.AUTH_REQUIRED);
    }

    public static long currentUserId() {
        return currentUser().userId();
    }

    /**
     * 可选登录态：公开 GET 接口用（列表/详情对登录用户增强匹配分与状态）。
     * 未登录返回 null；登录但令牌无效由 JwtAuthFilter/EntryPoint 处理。
     */
    public static Long currentUserIdOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser loginUser) {
            return loginUser.userId();
        }
        return null;
    }

    public static boolean isAdmin() {
        return currentUser().role() == UserRole.ADMIN;
    }
}
