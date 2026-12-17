package com.campusmate.post.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 发布求组帖请求（03-api-permissions-events.md §2.4）。
 * targetCourseId 与 timeSlots 必填（D3/BR-26）；技能 ≥1（D2）。
 */
public record CreateSeekPostRequest(
        @NotNull Long targetCourseId,
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 2000) String intro,
        @NotBlank @Size(max = 64) String expectedRole,
        @NotEmpty @Size(min = 1, max = 20) List<String> skills,
        @NotEmpty @Size(min = 1, max = 21) List<String> timeSlots,
        @NotNull Boolean acceptInvitation,
        @NotNull @Min(1) @Max(30) Integer validityDays) {
}
