package com.campusmate.recruit.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 申请状态（02-state-machines.md §4）。WITHDRAWN 为 P1，首版接口不暴露（D16）。
 */
public enum ApplicationStatus {
    PENDING, APPROVED, REJECTED, INVALIDATED, WITHDRAWN;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
