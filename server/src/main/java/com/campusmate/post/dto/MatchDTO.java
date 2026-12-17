package com.campusmate.post.dto;

import java.util.List;

/**
 * 匹配结果（03-api-permissions-events.md §3.6）。分数只用于排序和解释，不参与自动决策（AI-ACC-2）。
 * reasonSource 首版恒为 TEMPLATE；接入 LLM 后可为 LLM（03 §8.3）。
 */
public record MatchDTO(
        int score,
        List<MatchFactDTO> facts,
        String reason,
        String reasonSource) {
}
