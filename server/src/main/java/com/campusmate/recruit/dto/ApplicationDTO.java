package com.campusmate.recruit.dto;

import com.campusmate.post.dto.PublicUserDTO;

import java.time.LocalDateTime;

/**
 * 申请审核视图（01-domain-model.md §7 ApplicationDTO，作者视角，不含联系方式）。
 */
public record ApplicationDTO(
        long id,
        PublicUserDTO applicant,
        String reason,
        String expectedRole,
        String status,
        LocalDateTime createdAt) {
}
