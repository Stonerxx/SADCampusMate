package com.campusmate.ai.dto;

/**
 * AI 润色建议（仅建议，不写入，AI-AUT）。
 *
 * @param suggestion 润色后的文本；用户「应用/部分采纳/忽略」后自行决定（BR-10）
 * @param source     LLM=模型生成；MOCK=本地 Mock（AI_MOCK=true，仅开发/演示）
 */
public record PolishResponse(String suggestion, String source) {
}
