package com.campusmate.course;

import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.course.dto.CourseDTO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 课程目录公开接口（03-api-permissions-events.md §2.2）。
 * 分页约定：page 从 1 起，size 默认 20 最大 50。
 */
@RestController
@RequestMapping("/api/v1/courses")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping
    public ApiResponse<PageResult<CourseDTO>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String academicYear,
            @RequestParam(required = false) String term,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(courseService.list(q, academicYear, term, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<CourseDTO> detail(@PathVariable long id) {
        return ApiResponse.ok(courseService.detail(id));
    }
}
