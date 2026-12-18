package com.campusmate.post.dto;

/**
 * 求组帖列表查询参数（03-api-permissions-events.md §2.4）。
 * keyword（q）不匹配 intro（自我介绍），与招募帖约定一致。
 */
public record SeekListQuery(
        Long courseId,
        String grade,
        String major,
        String skill,
        String expectedRole,
        String timeSlot,
        Boolean acceptInvitation,
        String status,
        String q,
        String sort,
        long page,
        long size) {
}
