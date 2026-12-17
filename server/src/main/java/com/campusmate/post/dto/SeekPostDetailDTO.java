package com.campusmate.post.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 求组帖详情（01-domain-model.md §7）。带 teamPostId 时（作者视角）返回匹配。
 */
public record SeekPostDetailDTO(
        long id,
        String type,
        String title,
        Long targetCourseId,
        CourseBriefDTO course,
        PublicUserDTO author,
        List<String> skills,
        List<String> timeSlots,
        LocalDateTime expiresAt,
        String status,
        LocalDateTime createdAt,
        String intro,
        String expectedRole,
        boolean acceptInvitation,
        MatchDTO match,
        boolean isAuthor,
        boolean canInvite) {
}
