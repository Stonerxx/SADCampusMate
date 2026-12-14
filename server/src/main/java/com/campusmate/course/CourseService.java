package com.campusmate.course;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.course.dto.CourseDTO;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 课程目录查询（UC-15 的学生侧）。CSV 导入在 admin 切片实现。
 */
@Service
public class CourseService {

    private final CourseMapper courseMapper;

    public CourseService(CourseMapper courseMapper) {
        this.courseMapper = courseMapper;
    }

    /**
     * 公开列表：q（代码/名称模糊）、academicYear、term；只返回目录中可选的课程。
     */
    public PageResult<CourseDTO> list(String q, String academicYear, String term, long pageNo, long size) {
        LambdaQueryWrapper<Course> qw = new LambdaQueryWrapper<Course>()
                .eq(Course::getIsActive, true)
                .eq(StringUtils.hasText(academicYear), Course::getAcademicYear, academicYear)
                .eq(StringUtils.hasText(term), Course::getTerm, term)
                .and(StringUtils.hasText(q), w -> w.like(Course::getCode, q).or().like(Course::getName, q))
                .orderByAsc(Course::getCode);
        Page<Course> page = courseMapper.selectPage(new Page<>(pageNo, size), qw);
        return PageResult.of(page, page.getRecords().stream().map(CourseDTO::from).toList());
    }

    public CourseDTO detail(long id) {
        Course course = courseMapper.selectById(id);
        if (course == null || !Boolean.TRUE.equals(course.getIsActive())) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        return CourseDTO.from(course);
    }
}
