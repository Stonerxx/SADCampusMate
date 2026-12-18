package com.campusmate.post.dto;

import java.time.LocalDateTime;

/**
 * 招募帖列表查询参数（03-api-permissions-events.md §2.3）。
 * keyword（q）不匹配 description，避免「数据库」搜出简介里提到数据库的帖子（契约约定）。
 */
public record TeamListQuery(
        Long courseId,
        String grade,
        String major,
        String skill,
        String status,
        Boolean hasSlots,
        LocalDateTime deadlineBefore,
        String q,
        String sort,
        long page,
        long size) {
}
