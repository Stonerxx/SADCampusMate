package com.campusmate.recruit.dto;

import com.campusmate.post.dto.PublicUserDTO;

import java.time.LocalDateTime;

/**
 * 「我收到的邀请」视图（/me/invitations），带帖子与邀请人上下文。
 */
public record MyInvitationDTO(
        long id,
        long teamPostId,
        String teamPostTitle,
        PublicUserDTO inviter,
        String role,
        String message,
        String status,
        LocalDateTime createdAt) {
}
