package com.campusmate.message.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 订阅消息推送状态（01-domain-model.md §4）。
 * 模板 ID 未配置时落 SKIPPED，只保留站内消息（03-api-permissions-events.md §7.2）。
 */
public enum PushStatus {
    PENDING, SENT, FAILED, SKIPPED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
