package com.campusmate.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * PATCH /me：改昵称/年级/专业（UC-20）。
 */
public record UpdateMeRequest(
        @NotBlank(message = "昵称不能为空")
        @Size(max = 32, message = "昵称最长 32 字")
        String nickname,

        @Size(max = 16, message = "年级最长 16 字")
        String grade,

        @Size(max = 64, message = "专业最长 64 字")
        String major) {
}
