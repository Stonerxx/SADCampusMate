package com.campusmate.course.dto;

import java.time.LocalDateTime;

/**
 * 导入历史条目（03 §2.2 GET /admin/courses/imports）。
 */
public record ImportHistoryDTO(
        long id,
        String fileName,
        int totalRows,
        int insertedRows,
        int skippedRows,
        int errorRows,
        LocalDateTime createdAt) {
}
