package com.campusmate.recruit.dto;

/**
 * 联系方式条目（03-api-permissions-events.md §3.5）。
 * phone/qq 为 null 表示对方未填写或未公开（SEC-3）。
 */
public record ContactMemberDTO(
        long userId,
        String nickname,
        String role,
        String phone,
        String qq) {
}
