package com.campusmate.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * PATCH /me：改昵称/年级/专业/默认可用时段（UC-20）。
 * timeSlots 为 null 表示本次不改（PATCH 语义）；传空数组表示清空。
 */
public record UpdateMeRequest(
        @NotBlank(message = "昵称不能为空")
        @Size(max = 32, message = "昵称最长 32 字")
        String nickname,

        @Size(max = 16, message = "年级最长 16 字")
        String grade,

        @Size(max = 64, message = "专业最长 64 字")
        String major,

        @Size(max = 21, message = "默认时段最多 21 个时间片")
        List<String> timeSlots) {
}
