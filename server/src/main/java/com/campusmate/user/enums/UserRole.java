package com.campusmate.user.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 用户角色（01-domain-model.md §4）。数据库存 VARCHAR，@EnumValue 只支持字段。
 * ADMIN 由 ADMIN_OPENIDS 白名单产生（D9），不是业务超管。
 */
public enum UserRole {
    STUDENT, ADMIN;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
