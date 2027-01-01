package com.campusmate.buddy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 私信搭子帖作者（03-api-permissions-events.md §2.12）：
 * 感兴趣者向作者发起意向，落一条站内消息（BUDDY_CONTACT，不推送订阅消息）。
 */
public record BuddyContactRequest(
        @NotBlank(message = "私信内容不能为空")
        @Size(max = 200, message = "私信内容不能超过 200 字")
        String message,
        String channel) {
}
