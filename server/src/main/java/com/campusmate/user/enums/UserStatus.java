package com.campusmate.user.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

public enum UserStatus {
    ACTIVE, DISABLED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
