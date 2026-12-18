package com.campusmate.ai.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * AI 场景（01-domain-model.md §4）：两种低风险辅助角色，零写操作（AI-AUT）。
 */
public enum AiScene {
    MATCH_REASON, POLISH;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
