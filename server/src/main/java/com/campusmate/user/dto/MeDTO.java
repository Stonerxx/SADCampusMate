package com.campusmate.user.dto;

import com.campusmate.user.enums.UserRole;

import java.util.List;

/**
 * 当前用户资料（03-api-permissions-events.md §3.1）。
 * profileCompleted：昵称已改 + 年级/专业已填 + 技能 ≥1（D2/BR-27 发帖前置）。
 */
public record MeDTO(
        Long id,
        String nickname,
        UserRole role,
        String grade,
        String major,
        List<String> skills,
        boolean profileCompleted) {
}
