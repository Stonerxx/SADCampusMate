package com.campusmate.buddy.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 搭子分类（MVP，GitHub #17）。非课程场景的日常搭子，与课程组队（team_post/seek_post）区分。
 */
public enum BuddyCategory {
    MEAL("吃饭"),
    STUDY("自习"),
    SPORT("运动"),
    RIDE("拼车"),
    SHOPPING("逛街"),
    OTHER("其他");

    @EnumValue
    private final String dbValue = name();

    private final String label;

    BuddyCategory(String label) {
        this.label = label;
    }

    public String getDbValue() {
        return dbValue;
    }

    public String getLabel() {
        return label;
    }
}
