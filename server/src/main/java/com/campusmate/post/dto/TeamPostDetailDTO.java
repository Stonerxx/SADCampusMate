package com.campusmate.post.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 招募帖详情（01-domain-model.md §7 PostDetailDTO）：
 * 摘要字段 + description/roleRequirements + 匹配 + 联系方式状态 + 动作前置判断。
 * contactStatus：LOCKED（未确认）/AVAILABLE（已确认且至少一项可见）/NOT_SHARED（对方全隐藏）。
 */
public record TeamPostDetailDTO(
        long id,
        String type,
        String title,
        Long courseId,
        CourseBriefDTO course,
        PublicUserDTO author,
        List<String> skills,
        List<String> timeSlots,
        String location,
        int memberCount,
        int capacity,
        LocalDateTime deadline,
        LocalDateTime expiresAt,
        String status,
        LocalDateTime createdAt,
        String description,
        String roleRequirements,
        MatchDTO match,
        String contactStatus,
        boolean isAuthor,
        boolean applied,
        boolean isMember,
        boolean canApply) {
}
