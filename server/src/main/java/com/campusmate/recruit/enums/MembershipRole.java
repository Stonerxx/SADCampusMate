package com.campusmate.recruit.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 成员角色（01-domain-model.md §4）：发起者 / 普通成员。
 */
public enum MembershipRole {
    INITIATOR, MEMBER;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
