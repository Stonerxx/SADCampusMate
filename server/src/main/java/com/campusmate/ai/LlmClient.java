package com.campusmate.ai;

import com.campusmate.ai.enums.AiScene;

/**
 * LLM 客户端抽象：mock 与真实实现可切换（app.ai.mock），
 * 调用方（AiService）不感知实现，只处理降级（AI-LAT-3）。
 */
public interface LlmClient {

    /**
     * 一次对话补全。
     *
     * @return 模型输出文本（不含前缀/解释）；不可用时抛 {@link LlmUnavailableException}
     */
    String complete(AiScene scene, String systemPrompt, String userPrompt);

    /** 实际使用的模型名；mock 实现返回 "mock"，响应 source 据此标注。 */
    String model();
}
