package com.campusmate.ai.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * LLM 调用计量状态（01-domain-model.md §3.9）：缓存命中不计量（未发生调用）。
 */
public enum AiUsageStatus {
    /** 调用成功 */
    USED,
    /** 调用失败（已降级） */
    FAILED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
