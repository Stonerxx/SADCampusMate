package com.campusmate.post.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 求组帖状态（02-state-machines.md §3）。
 */
public enum SeekPostStatus {
    ACTIVE, PAUSED, CLOSED, EXPIRED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
