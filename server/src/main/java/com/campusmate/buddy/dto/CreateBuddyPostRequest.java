package com.campusmate.buddy.dto;

import com.campusmate.buddy.enums.BuddyCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 发布搭子帖（MVP，GitHub #17）。
 * description 不含联系方式（BR-19）；meetTime 可选但必须晚于当前时间；capacity 可选，NULL=不限。
 */
public record CreateBuddyPostRequest(
        @NotNull BuddyCategory category,
        @NotBlank @Size(max = 500) String description,
        @Size(max = 128) String place,
        LocalDateTime meetTime,
        @Min(2) @Max(20) Integer capacity) {
}
