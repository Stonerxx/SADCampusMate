package com.campusmate.post.dto;

import java.util.List;

/**
 * 用户公开信息（01-domain-model.md §7）。任何列表/详情都不含手机号/QQ/openid（SEC-3）。
 */
public record PublicUserDTO(
        long id,
        String nickname,
        String avatarUrl,
        String grade,
        String major,
        List<String> skills) {
}
