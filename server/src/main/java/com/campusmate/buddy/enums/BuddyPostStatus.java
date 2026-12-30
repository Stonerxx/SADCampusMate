package com.campusmate.buddy.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 搭子帖状态（MVP，GitHub #17）：
 * OPEN=招募中；CLOSED=作者已关闭（约到人/取消）。
 * 不设过期自动流转——线下场景时间性强，过期搭子帖由作者自行关闭（轻量化取舍，02-state-machines.md §6）。
 */
public enum BuddyPostStatus {
    OPEN, CLOSED;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
