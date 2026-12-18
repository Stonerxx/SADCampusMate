package com.campusmate.post.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/**
 * 重新发布（重置同一帖，保留团队）：重设截止与有效期（02-state-machines.md §2.2）。
 */
public record RepublishTeamPostRequest(
        @NotNull LocalDateTime deadline,
        @NotNull @Min(1) @Max(30) Integer validityDays) {
}
