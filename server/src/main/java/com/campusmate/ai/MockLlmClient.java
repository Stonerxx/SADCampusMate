package com.campusmate.ai;

import com.campusmate.ai.enums.AiScene;

/**
 * 本地/演示模式（AI_MOCK=true，默认）：确定性输出，不访问网络。
 * - POLISH：返回清理稿（去尾部标点；上限截断由 polish 流程在恢复联系方式后统一执行）；
 * - MATCH_REASON：按 §8.3 模板句式拼事实，与降级行为一致；
 * 响应 source/reasonSource 按 model()="mock" 标注为 MOCK/TEMPLATE，如实反映产出方式。
 */
public class MockLlmClient implements LlmClient {

    @Override
    public String complete(AiScene scene, String systemPrompt, String userPrompt) {
        return switch (scene) {
            case POLISH -> AiService.cleanDraft(userPrompt);
            case MATCH_REASON -> templateFromPrompt(userPrompt);
        };
    }

    @Override
    public String model() {
        return "mock";
    }

    /** 与 MatchService.buildReason 同句式（03 §8.3 模板文案），mock 与降级行为一致。 */
    static String templateFromPrompt(String userPrompt) {
        String marker = "匹配事实：";
        int idx = userPrompt == null ? -1 : userPrompt.indexOf(marker);
        String facts = idx >= 0 ? userPrompt.substring(idx + marker.length()).trim() : "";
        if (facts.isEmpty()) {
            return "匹配信息还不多，建议先看看课程和技能是否合适。";
        }
        return "你们" + facts + "。";
    }
}
