package com.campusmate.user.dto;

/**
 * 本人联系方式（GET/PUT /me/contact）。
 * 注意：与组队场景的 ContactDTO（SEC-3，仅 ContactService 构造）不是同一个 DTO。
 */
public record MyContactDTO(
        Long userId,
        String phone,
        String qq,
        boolean phoneVisible,
        boolean qqVisible) {
}
