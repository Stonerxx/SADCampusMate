package com.campusmate.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * PUT /me/skills：全量替换技能标签。
 */
public record SkillsRequest(
        @NotNull(message = "技能不能为空")
        @Size(min = 1, max = 10, message = "技能标签 1-10 个")
        List<@NotBlank(message = "技能名不能为空") @Size(max = 20, message = "技能名最长 20 字") String> skills) {
}
