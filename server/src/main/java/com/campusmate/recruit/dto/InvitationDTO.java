package com.campusmate.recruit.dto;

import com.campusmate.post.dto.PublicUserDTO;

import java.time.LocalDateTime;

/**
 * 邀请视图（作者视角，01-domain-model.md §7 InvitationDTO）。
 */
public record InvitationDTO(
        long id,
        PublicUserDTO invitee,
        long seekPostId,
        String role,
        String message,
        String status,
        LocalDateTime createdAt) {
}
