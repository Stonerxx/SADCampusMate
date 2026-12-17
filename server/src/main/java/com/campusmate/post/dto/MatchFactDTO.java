package com.campusmate.post.dto;

/**
 * 匹配事实（03-api-permissions-events.md §8.3）：确定性输出，权重与解释一一对应。
 */
public record MatchFactDTO(String code, int weight, String detail) {
}
