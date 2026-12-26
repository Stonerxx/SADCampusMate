package com.campusmate.recruit.dto;

import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.PublicUserDTO;

import java.time.LocalDateTime;

/**
 * 申请审核视图（01-domain-model.md §7 ApplicationDTO，作者视角，不含联系方式）。
 * match：申请人与招募帖的匹配（UC-10），与首页/详情/推荐理由同口径（03 §8.4）——
 * 来源=本人最近有效同课程求组帖（SEEK_POST，上限 100）或个人资料（PROFILE，35/50）；
 * apply 响应暂不计算（null）。
 */
public record ApplicationDTO(
        long id,
        PublicUserDTO applicant,
        String reason,
        String expectedRole,
        String status,
        LocalDateTime createdAt,
        MatchDTO match) {
}
