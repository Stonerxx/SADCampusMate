package com.campusmate.buddy.dto;

import com.campusmate.buddy.enums.BuddyCategory;
import com.campusmate.post.dto.PublicUserDTO;

import java.time.LocalDateTime;

/**
 * 搭子帖（列表与详情共用）。author 为公开信息，不含联系方式（SEC-3）。
 */
public record BuddyPostDTO(
        Long id,
        PublicUserDTO author,
        BuddyCategory category,
        String description,
        String place,
        LocalDateTime meetTime,
        Integer capacity,
        String status,
        boolean isAuthor,
        LocalDateTime createdAt) {
}
