package com.campusmate.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.post.dto.CourseBriefDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.entity.PostSkill;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.mapper.PostSkillMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSkill;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSkillMapper;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 帖子 DTO 组装：批量加载作者公开信息、技能标签、课程摘要。
 * 所有出口都是公开字段，不含联系方式（SEC-3）。
 */
@Component
public class PostAssembler {

    private final UserMapper userMapper;
    private final UserSkillMapper userSkillMapper;
    private final PostSkillMapper postSkillMapper;
    private final CourseMapper courseMapper;

    public PostAssembler(UserMapper userMapper, UserSkillMapper userSkillMapper,
                         PostSkillMapper postSkillMapper, CourseMapper courseMapper) {
        this.userMapper = userMapper;
        this.userSkillMapper = userSkillMapper;
        this.postSkillMapper = postSkillMapper;
        this.courseMapper = courseMapper;
    }

    public PublicUserDTO user(long userId) {
        return users(List.of(userId)).get(userId);
    }

    public Map<Long, PublicUserDTO> users(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> skills = userSkillMapper.selectList(new LambdaQueryWrapper<UserSkill>()
                        .in(UserSkill::getUserId, userIds)).stream()
                .collect(Collectors.groupingBy(UserSkill::getUserId,
                        Collectors.mapping(UserSkill::getSkillName, Collectors.toList())));
        Map<Long, PublicUserDTO> result = new HashMap<>();
        for (User u : userMapper.selectBatchIds(userIds)) {
            result.put(u.getId(), new PublicUserDTO(u.getId(), u.getNickname(), u.getAvatarUrl(),
                    u.getGrade(), u.getMajor(), skills.getOrDefault(u.getId(), List.of())));
        }
        return result;
    }

    public List<String> postSkills(PostType type, long postId) {
        return postSkills(type, List.of(postId)).getOrDefault(postId, List.of());
    }

    public Map<Long, List<String>> postSkills(PostType type, Collection<Long> postIds) {
        if (postIds == null || postIds.isEmpty()) {
            return Map.of();
        }
        return postSkillMapper.selectList(new LambdaQueryWrapper<PostSkill>()
                        .eq(PostSkill::getPostType, type)
                        .in(PostSkill::getPostId, postIds)).stream()
                .collect(Collectors.groupingBy(PostSkill::getPostId,
                        Collectors.mapping(PostSkill::getSkillName, Collectors.toList())));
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
                .collect(Collectors.toMap(Course::getId,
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
