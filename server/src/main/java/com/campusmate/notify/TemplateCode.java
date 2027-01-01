package com.campusmate.notify;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.message.enums.MessageType;

import java.util.List;

/**
 * 订阅消息模板编码（03-api-permissions-events.md §7.2）：
 * T1 新申请 / T2 审核结果 / T3 收到邀请 / T4 邀请结果 / T5 到期与失效。
 * 实际模板 ID 放配置 WX_TEMPLATE_*；本地/未申请时为空 → 推送 SKIPPED，只落站内消息。
 */
public enum TemplateCode {
    T1, T2, T3, T4, T5;

    public static final List<TemplateCode> ALL = List.of(values());

    /** 站内消息事件 → 订阅模板；SYSTEM/BUDDY_CONTACT 不推送（无对应订阅模板）。 */
    public static TemplateCode of(MessageType type) {
        return switch (type) {
            case APPLICATION_CREATED -> T1;
            case APPLICATION_APPROVED, APPLICATION_REJECTED -> T2;
            case INVITATION_CREATED -> T3;
            case INVITATION_ACCEPTED, INVITATION_REJECTED -> T4;
            case APPLICATION_INVALIDATED, INVITATION_INVALIDATED,
                    POST_EXPIRING, POST_EXPIRED, MEMBERSHIP_ENDED -> T5;
            case BUDDY_CONTACT, BUDDY_EXCHANGE, SYSTEM -> null;
        };
    }

    public static TemplateCode parse(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "模板编码不正确: " + code);
        }
    }
}
