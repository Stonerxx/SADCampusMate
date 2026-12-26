package com.campusmate.post.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 帖子列表项（01-domain-model.md §7 PostSummaryDTO）。
 * courseId/targetCourseId 按帖子类型二选一赋值；matchScore 仅登录视角有值；
 * matchSource/matchMax 与 matchScore 同生共死（03 §8.4：SEEK_POST=100 / PROFILE=35 或 50）。
 */
public record PostSummaryDTO(
        long id,
        String type,
        String title,
        Long courseId,
        Long targetCourseId,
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
        Integer matchScore,
        String matchSource,
        Integer matchMax,
        LocalDateTime createdAt) {
}
