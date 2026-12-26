package com.campusmate.post.dto;

import java.util.List;

/**
 * 匹配结果（03-api-permissions-events.md §3.6）。分数只用于排序和解释，不参与自动决策（AI-ACC-2）。
 * reasonSource 首版恒为 TEMPLATE；接入 LLM 后可为 LLM（03 §8.3）。
 *
 * source/maxScore：匹配资料的来源与该来源下的理论满分上限（03 §8.4）——
 * SEEK_POST=100（课程/角色/时间取自求组帖）；PROFILE=35（无默认时段）/50（有默认时段）。
 */
public record MatchDTO(
        int score,
        List<MatchFactDTO> facts,
        String reason,
        String reasonSource,
        String source,
        Integer maxScore) {

    public static final String SOURCE_SEEK_POST = "SEEK_POST";
    public static final String SOURCE_PROFILE = "PROFILE";

    /** 学生看团队方向的满分上限：无默认时段 35，有默认时段 50（03 §8.4） */
    public static int profileMaxScore(boolean hasTimeSlots) {
        return hasTimeSlots ? 50 : 35;
    }
}
