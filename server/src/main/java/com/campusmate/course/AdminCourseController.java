package com.campusmate.course;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.course.dto.CourseImportResult;
import com.campusmate.course.dto.ImportHistoryDTO;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理员课程目录（03-api-permissions-events.md §2.2）：
 * CSV 导入（≤2MB）+ 导入历史；权限 = ADMIN_OPENIDS 白名单（04-open-decisions.md D9）。
 */
@RestController
@RequestMapping("/api/v1/admin/courses")
public class AdminCourseController {

    private final CourseImportService courseImportService;

    public AdminCourseController(CourseImportService courseImportService) {
        this.courseImportService = courseImportService;
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CourseImportResult> importCsv(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(courseImportService.importCsv(SecurityUtil.currentUserId(), file));
    }

    @GetMapping("/imports")
    public ApiResponse<PageResult<ImportHistoryDTO>> imports(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(courseImportService.imports(page, size));
    }
}
