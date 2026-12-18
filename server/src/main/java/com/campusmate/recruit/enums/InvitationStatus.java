package com.campusmate.recruit.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 邀请状态（02-state-machines.md §5）。
 */
public enum InvitationStatus {
    PENDING, ACCEPTED, REJECTED, INVALIDATED, WITHDRAWN;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
