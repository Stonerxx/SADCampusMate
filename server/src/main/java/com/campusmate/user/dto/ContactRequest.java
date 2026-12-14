package com.campusmate.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * PUT /me/contact：改联系方式与可见开关（字段可选留空表示删除）。
 */
public record ContactRequest(
        @Pattern(regexp = "^1\\d{10}$", message = "手机号格式不正确")
        String phone,

        @Pattern(regexp = "^\\d{5,12}$", message = "QQ 号格式不正确")
        String qq,

        @NotNull(message = "phoneVisible 不能为空")
        Boolean phoneVisible,

        @NotNull(message = "qqVisible 不能为空")
        Boolean qqVisible) {
}
