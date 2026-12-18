package com.campusmate.post.dto;

/**
 * 邀请候选（GET /team-posts/{id}/invite-candidates）：有效求组帖 + 匹配分。
 * 默认只取同课程、接受邀请开关开启（D19/BR-8）。
 */
public record InviteCandidateDTO(
        long seekPostId,
        String title,
        PublicUserDTO author,
        String expectedRole,
        java.util.List<String> skills,
        java.util.List<String> timeSlots,
        MatchDTO match) {
}
