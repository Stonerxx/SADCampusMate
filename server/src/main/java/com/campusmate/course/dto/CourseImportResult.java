package com.campusmate.course.dto;

import java.util.List;

/**
 * CSV 导入汇总（03 §2.2）：新增/重复跳过/错误行（BR-21/BR-22）。
 *
 * @param errors 错误明细（行号 + 原因）；同文件重复上传（file_hash 幂等）返回历史结果
 */
public record CourseImportResult(
        long importId,
        String fileName,
        int totalRows,
        int insertedRows,
        int skippedRows,
        int errorRows,
        List<RowError> errors) {

    public record RowError(int row, String message) {
    }
}
