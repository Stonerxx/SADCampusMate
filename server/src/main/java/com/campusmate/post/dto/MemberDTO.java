package com.campusmate.post.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 成员公开信息（GET /team-posts/{id}/members）。不含联系方式（SEC-3）。
 */
public record MemberDTO(
        long userId,
        String nickname,
        String avatarUrl,
        String grade,
        String major,
        List<String> skills,
        String role,
        LocalDateTime joinedAt) {
}
