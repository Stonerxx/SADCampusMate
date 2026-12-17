package com.campusmate.recruit.dto;

import java.util.List;

/**
 * 团队联系方式（唯一出口 GET /team-posts/{id}/contacts，SEC-3）。
 * contactStatus：AVAILABLE（至少一人公开）/NOT_SHARED（全员隐藏）。
 */
public record ContactsDTO(
        String contactStatus,
        List<ContactMemberDTO> members) {
}
