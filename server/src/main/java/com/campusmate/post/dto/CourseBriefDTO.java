package com.campusmate.post.dto;

/**
 * 帖子里引用的课程摘要。
 */
public record CourseBriefDTO(
        long id,
        String code,
        String name,
        String academicYear,
        String term) {
}
