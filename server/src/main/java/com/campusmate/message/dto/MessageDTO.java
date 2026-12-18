package com.campusmate.message.dto;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 消息中心条目（03-api-permissions-events.md §3.7）。payload 不含敏感字段（BR-19）。
 */
public record MessageDTO(
        long id,
        String type,
        String title,
        String content,
        Map<String, Object> payload,
        boolean isRead,
        LocalDateTime createdAt) {
}
