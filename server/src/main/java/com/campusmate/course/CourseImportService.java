package com.campusmate.course;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.course.dto.CourseImportResult;
import com.campusmate.course.dto.ImportHistoryDTO;
import com.campusmate.course.entity.Course;
import com.campusmate.course.entity.CourseImport;
import com.campusmate.course.mapper.CourseImportMapper;
import com.campusmate.course.mapper.CourseMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * 管理员 CSV 课程导入（UC-15，03 §2.2）：
 * - 列：课程代码,课程名称,学年,学期[,目标年级,目标专业]（首行表头自动忽略；学年如 2026-2027）；
 * - 文件 ≤2MB；BR-21 按「代码+学年+学期」去重（文件内 + 目录唯一键双重兜底）；BR-22 file_hash 幂等；
 * - 逐行容错：错误行计入 error_rows 并给出原因，其余正常导入（无整体回滚，导入审计保留）。
 */
@Service
public class CourseImportService {

    private static final Logger log = LoggerFactory.getLogger(CourseImportService.class);

    private static final long MAX_FILE_SIZE = 2L * 1024 * 1024;
    private static final TypeReference<List<CourseImportResult.RowError>> ROW_ERRORS =
            new TypeReference<>() {
            };

    private final CourseMapper courseMapper;
    private final CourseImportMapper courseImportMapper;
    private final ObjectMapper mapper;

    public CourseImportService(CourseMapper courseMapper, CourseImportMapper courseImportMapper,
                               ObjectMapper mapper) {
        this.courseMapper = courseMapper;
        this.courseImportMapper = courseImportMapper;
        this.mapper = mapper;
    }

    public CourseImportResult importCsv(long adminId, MultipartFile file) {
        requireAdmin();
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请选择要导入的 CSV 文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "文件不能超过 2MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "文件读取失败");
        }
        String hash = sha256(bytes);

        // BR-22：同文件重复上传幂等返回历史汇总
        CourseImport existing = courseImportMapper.selectOne(new LambdaQueryWrapper<CourseImport>()
                .eq(CourseImport::getFileHash, hash));
        if (existing != null) {
            log.info("CSV 幂等命中 fileHash={} importId={}", hash, existing.getId());
            return toResult(existing);
        }

        int total = 0;
        int inserted = 0;
        int skipped = 0;
        List<CourseImportResult.RowError> errors = new ArrayList<>();
        Set<String> seenInFile = new HashSet<>(); // 文件内去重（BR-21）

        try (Reader reader = new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.parse(reader)) {
            for (CSVRecord record : parser) {
                int rowNo = (int) record.getRecordNumber();
                if (isHeader(record)) {
                    continue;
                }
                total++;
                CourseImportResult.RowError error = parseRow(record);
                if (error != null) {
                    errors.add(error);
                    continue;
                }
                String code = cell(record, 0);
                String year = cell(record, 2);
                String term = cell(record, 3);
                if (!seenInFile.add(code + "|" + year + "|" + term)) {
                    skipped++;
                    continue;
                }
                Course course = new Course();
                course.setCode(code);
                course.setName(cell(record, 1));
                course.setAcademicYear(year);
                course.setTerm(term);
                course.setTargetGrade(blankToNull(cell(record, 4)));
                course.setTargetMajor(blankToNull(cell(record, 5)));
                course.setIsActive(true);
                course.setCreatedBy(adminId);
                try {
                    courseMapper.insert(course);
                    inserted++;
                } catch (DuplicateKeyException e) {
                    // 目录中已存在（uk_course_code_term），BR-21 重复跳过
                    skipped++;
                }
            }
        } catch (Exception e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "CSV 解析失败: " + e.getMessage());
        }

        CourseImport record = new CourseImport();
        record.setAdminId(adminId);
        record.setFileName(file.getOriginalFilename());
        record.setFileHash(hash);
        record.setTotalRows(total);
        record.setInsertedRows(inserted);
        record.setSkippedRows(skipped);
        record.setErrorRows(errors.size());
        record.setErrorDetail(errors.isEmpty() ? null : writeErrors(errors));
        courseImportMapper.insert(record);
        log.info("课程 CSV 导入完成 importId={} total={} inserted={} skipped={} errors={}",
                record.getId(), total, inserted, skipped, errors.size());
        return toResult(record);
    }

    public PageResult<ImportHistoryDTO> imports(long pageNo, long size) {
        requireAdmin();
        Page<CourseImport> page = courseImportMapper.selectPage(new Page<>(pageNo, size),
                new LambdaQueryWrapper<CourseImport>()
                        .orderByDesc(CourseImport::getCreatedAt)
                        .orderByDesc(CourseImport::getId));
        return PageResult.of(page, page.getRecords().stream()
                .map(r -> new ImportHistoryDTO(r.getId(), r.getFileName(), nz(r.getTotalRows()),
                        nz(r.getInsertedRows()), nz(r.getSkippedRows()), nz(r.getErrorRows()),
                        r.getCreatedAt()))
                .toList());
    }

    // ============================== 内部工具 ==============================

    /** 校验并返回错误（null = 通过）。 */
    private static CourseImportResult.RowError parseRow(CSVRecord record) {
        int rowNo = (int) record.getRecordNumber();
        String code = cell(record, 0);
        String name = cell(record, 1);
        String year = cell(record, 2);
        String term = cell(record, 3);
        if (code.isEmpty() || name.isEmpty() || year.isEmpty() || term.isEmpty()) {
            return new CourseImportResult.RowError(rowNo, "必填列缺失（课程代码/名称/学年/学期）");
        }
        if (code.length() > 32) {
            return new CourseImportResult.RowError(rowNo, "课程代码超长（≤32）");
        }
        if (name.length() > 128) {
            return new CourseImportResult.RowError(rowNo, "课程名称超长（≤128）");
        }
        if (!year.matches("\\d{4}-\\d{4}")) {
            return new CourseImportResult.RowError(rowNo, "学年格式应为 2026-2027");
        }
        if (!"1".equals(term) && !"2".equals(term)) {
            return new CourseImportResult.RowError(rowNo, "学期应为 1 或 2");
        }
        String grade = cell(record, 4);
        String major = cell(record, 5);
        if (grade.length() > 32 || major.length() > 64) {
            return new CourseImportResult.RowError(rowNo, "目标年级（≤32）/专业（≤64）超长");
        }
        return null;
    }

    /** 首行表头自动忽略（兼容带/不带表头，容忍 BOM）。 */
    private static boolean isHeader(CSVRecord record) {
        String first = cell(record, 0).replace("﻿", "");
        return "课程代码".equals(first) || "code".equalsIgnoreCase(first);
    }

    private static String cell(CSVRecord record, int idx) {
        return record.size() > idx ? record.get(idx).trim() : "";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }

    private static void requireAdmin() {
        if (!SecurityUtil.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅管理员可导入课程");
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private String writeErrors(List<CourseImportResult.RowError> errors) {
        try {
            return mapper.writeValueAsString(errors);
        } catch (Exception e) {
            return "[]";
        }
    }

    private CourseImportResult toResult(CourseImport record) {
        List<CourseImportResult.RowError> errors = List.of();
        if (record.getErrorDetail() != null && !record.getErrorDetail().isBlank()) {
            try {
                errors = mapper.readValue(record.getErrorDetail(), ROW_ERRORS);
            } catch (Exception e) {
                log.warn("导入错误明细解析失败 importId={}", record.getId());
            }
        }
        return new CourseImportResult(record.getId(), record.getFileName(), nz(record.getTotalRows()),
                nz(record.getInsertedRows()), nz(record.getSkippedRows()), nz(record.getErrorRows()), errors);
    }
}
