package com.campusmate.course.dto;

import com.campusmate.course.entity.Course;

/**
 * 课程目录公开信息。
 */
public record CourseDTO(
        Long id,
        String code,
        String name,
        String academicYear,
        String term,
        String targetGrade,
        String targetMajor,
        String teacher,
        String campus) {

    public static CourseDTO from(Course c) {
        return new CourseDTO(c.getId(), c.getCode(), c.getName(), c.getAcademicYear(), c.getTerm(),
                c.getTargetGrade(), c.getTargetMajor(), c.getTeacher(), c.getCampus());
    }
}
