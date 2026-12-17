package com.campusmate.recruit.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 成员关系状态（02-state-machines.md §6）。ENDED 是终态，重新加入走新行。
 */
public enum MembershipStatus {
    ACTIVE, ENDED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
