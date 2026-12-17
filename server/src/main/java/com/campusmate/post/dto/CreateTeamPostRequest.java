package com.campusmate.post.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 发布招募帖请求（03-api-permissions-events.md §3.2）。
 * capacity 含发起者（D4）；deadline ≤ expires_at（BR-5）；validityDays ∈ {7,15,30}。
 */
public record CreateTeamPostRequest(
        @NotNull Long courseId,
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 2000) String description,
        @NotNull @Min(2) @Max(20) Integer capacity,
        @Size(max = 255) String roleRequirements,
        @Size(max = 20) List<String> skills,
        @Size(max = 21) List<String> timeSlots,
        @Size(max = 128) String location,
        @NotNull LocalDateTime deadline,
        @NotNull @Min(1) @Max(30) Integer validityDays) {
}
