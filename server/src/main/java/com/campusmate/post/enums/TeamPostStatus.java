package com.campusmate.post.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 招募帖状态（02-state-machines.md §2）。
 * FILLED 不因到期转 EXPIRED；"已截止但未过期"不是状态，由 deadline 派生（D5）。
 */
public enum TeamPostStatus {
    RECRUITING, PAUSED, FILLED, CLOSED, EXPIRED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
