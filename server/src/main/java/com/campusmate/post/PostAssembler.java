package com.campusmate.post;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.post.dto.CourseBriefDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.user.entity.User;
import com.campusmate.user.mapper.UserMapper;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 帖子 DTO 组装：批量加载作者公开信息与课程摘要。
 * 所有出口都是公开字段，不含联系方式（SEC-3）。
 * V4 起技能标签改为实体上的 JSON 列（user.skills / team_post.skills / seek_post.skills），
 * 由调用方经 {@link JsonUtil#readStringList} 直接解析，不再单独批量加载。
 */
@Component
public class PostAssembler {

    private final UserMapper userMapper;
    private final CourseMapper courseMapper;
    private final JsonUtil json;

    public PostAssembler(UserMapper userMapper, CourseMapper courseMapper, JsonUtil json) {
        this.userMapper = userMapper;
        this.courseMapper = courseMapper;
        this.json = json;
    }

    public PublicUserDTO user(long userId) {
        return users(List.of(userId)).get(userId);
    }

    public Map<Long, PublicUserDTO> users(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, PublicUserDTO> result = new HashMap<>();
        for (User u : userMapper.selectBatchIds(userIds)) {
            result.put(u.getId(), new PublicUserDTO(u.getId(), u.getNickname(), u.getAvatarUrl(),
                    u.getGrade(), u.getMajor(), json.readStringList(u.getSkills())));
        }
        return result;
    }

    public CourseBriefDTO course(long courseId) {
        Map<Long, CourseBriefDTO> map = courses(List.of(courseId));
        return map.get(courseId);
    }

    public Map<Long, CourseBriefDTO> courses(Collection<Long> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return Map.of();
        }
        return courseMapper.selectBatchIds(courseIds).stream()
                .collect(java.util.stream.Collectors.toMap(Course::getId,
                        c -> new CourseBriefDTO(c.getId(), c.getCode(), c.getName(),
                                c.getAcademicYear(), c.getTerm())));
    }

    /** 帖子引用的课程必须来自有效目录（03 §2.3 发布守卫）。 */
    public Course requireActiveCourse(long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Boolean.TRUE.equals(course.getIsActive())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "课程不存在或不在可选目录中");
        }
        return course;
    }
}
