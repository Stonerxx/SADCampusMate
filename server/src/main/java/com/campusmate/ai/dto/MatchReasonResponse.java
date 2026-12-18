package com.campusmate.ai.dto;

/**
 * AI 推荐理由（03 §3.6 / §8.3）：事实仍由确定性规则给出，LLM 只做「事实 → 一句话」转写。
 *
 * @param reason       推荐理由，≤80 字
 * @param reasonSource LLM=模型生成；TEMPLATE=规则模板（LLM 失败/未接入时降级，AI-LAT-3）
 */
public record MatchReasonResponse(String reason, String reasonSource) {
}
