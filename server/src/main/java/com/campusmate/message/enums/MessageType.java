package com.campusmate.message.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 站内消息事件类型（03-api-permissions-events.md §7.1）。
 */
public enum MessageType {
    APPLICATION_CREATED,
    APPLICATION_APPROVED,
    APPLICATION_REJECTED,
    APPLICATION_INVALIDATED,
    INVITATION_CREATED,
    INVITATION_ACCEPTED,
    INVITATION_REJECTED,
    INVITATION_INVALIDATED,
    POST_EXPIRING,
    POST_EXPIRED,
    MEMBERSHIP_ENDED,
    BUDDY_CONTACT,
    BUDDY_EXCHANGE,
    SYSTEM;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
