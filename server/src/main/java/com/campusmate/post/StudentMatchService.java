package com.campusmate.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.SeekPostStatus;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSkill;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSkillMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「学生看团队」方向的统一匹配（03 §8.4，PR #7 三方确认口径）：
 * - 资料来源优先级：本人指定求组帖 → 本人最近有效同课程求组帖 → 个人资料（技能/年级/专业/默认时段）；
 * - 课程与角色只来自求组帖；年级/专业只来自个人资料；技能/时间优先求组帖，缺失用个人默认值，时段不合并；
 * - source=SEEK_POST 上限 100；PROFILE 无默认时段上限 35、有默认时段 50；
 * - 首页列表、详情页、AI 推荐理由、申请审核列表全部走本类，保证同帖同人同分。
 */
@Service
public class StudentMatchService {

    private final UserMapper userMapper;
    private final UserSkillMapper userSkillMapper;
    private final SeekPostMapper seekPostMapper;
    private final PostAssembler assembler;
    private final MatchService matchService;
    private final JsonUtil json;

    public StudentMatchService(UserMapper userMapper, UserSkillMapper userSkillMapper,
                               SeekPostMapper seekPostMapper, PostAssembler assembler,
                               MatchService matchService, JsonUtil json) {
        this.userMapper = userMapper;
        this.userSkillMapper = userSkillMapper;
        this.seekPostMapper = seekPostMapper;
        this.assembler = assembler;
        this.matchService = matchService;
        this.json = json;
    }

    /** 匹配用的个人资料快照（含默认时段，列表场景批量复用） */
    public record StudentProfile(String grade, String major, List<String> skills, List<String> timeSlots) {
    }

    public StudentProfile profile(long studentId) {
        return profiles(List.of(studentId)).getOrDefault(studentId, new StudentProfile(null, null, List.of(), List.of()));
    }

    public Map<Long, StudentProfile> profiles(Collection<Long> studentIds) {
        if (studentIds == null || studentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> skills = userSkillMapper.selectList(new LambdaQueryWrapper<UserSkill>()
                        .in(UserSkill::getUserId, studentIds)).stream()
                .collect(java.util.stream.Collectors.groupingBy(UserSkill::getUserId,
                        java.util.stream.Collectors.mapping(UserSkill::getSkillName, java.util.stream.Collectors.toList())));
        Map<Long, StudentProfile> result = new HashMap<>();
        for (User u : userMapper.selectBatchIds(studentIds)) {
            result.put(u.getId(), new StudentProfile(u.getGrade(), u.getMajor(),
                    skills.getOrDefault(u.getId(), List.of()), json.readStringList(u.getTimeSlots())));
        }
        return result;
    }

    /** 本人指定求组帖（详情页 seekPostId 参数），校验归属后原样使用 */
    public SeekPost designatedSeek(long studentId, Long seekPostId) {
        if (seekPostId == null) {
            return null;
        }
        SeekPost seek = seekPostMapper.selectById(seekPostId);
        if (seek == null || !seek.getAuthorId().equals(studentId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能使用自己的求组帖计算匹配");
        }
        return seek;
    }

    /** 本人某课程最近一条有效求组帖（ACTIVE 且未过期），没有则 null */
    public SeekPost latestValidSeek(long studentId, long courseId, LocalDateTime now) {
        List<SeekPost> list = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .eq(SeekPost::getAuthorId, studentId)
                .eq(SeekPost::getTargetCourseId, courseId)
                .eq(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .gt(SeekPost::getExpiresAt, now)
                .orderByDesc(SeekPost::getCreatedAt)
                .orderByDesc(SeekPost::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 多人同一课程的最近有效求组帖，按作者分组取最近一条（申请审核列表批量用） */
    public Map<Long, SeekPost> latestValidSeekByAuthor(Collection<Long> studentIds, long courseId,
                                                       LocalDateTime now) {
        if (studentIds == null || studentIds.isEmpty()) {
            return Map.of();
        }
        List<SeekPost> list = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .in(SeekPost::getAuthorId, studentIds)
                .eq(SeekPost::getTargetCourseId, courseId)
                .eq(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .gt(SeekPost::getExpiresAt, now)
                .orderByDesc(SeekPost::getCreatedAt)
                .orderByDesc(SeekPost::getId));
        Map<Long, SeekPost> latest = new HashMap<>();
        for (SeekPost s : list) {
            latest.putIfAbsent(s.getAuthorId(), s);
        }
        return latest;
    }

    /** 本人全部有效求组帖，按课程分组取最近一条（首页列表批量用） */
    public Map<Long, SeekPost> latestValidSeekByCourse(long studentId, LocalDateTime now) {
        List<SeekPost> list = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .eq(SeekPost::getAuthorId, studentId)
                .eq(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .gt(SeekPost::getExpiresAt, now)
                .orderByDesc(SeekPost::getCreatedAt)
                .orderByDesc(SeekPost::getId));
        Map<Long, SeekPost> latest = new HashMap<>();
        for (SeekPost s : list) {
            latest.putIfAbsent(s.getTargetCourseId(), s);
        }
        return latest;
    }

    /** 完整匹配（详情/推荐理由/申请审核）：按资料来源优先级取数并打分 */
    public MatchDTO match(long studentId, long courseId, MatchService.TeamInput team,
                          Long designatedSeekPostId, LocalDateTime now) {
        StudentProfile profile = profile(studentId);
        SeekPost seek = designatedSeek(studentId, designatedSeekPostId);
        if (seek == null) {
            seek = latestValidSeek(studentId, courseId, now);
        }
        return matchWith(profile, seek, team, now);
    }

    /** 资料已预取的批量匹配（首页列表）：seek 为 null 时走个人资料 */
    public MatchDTO matchWith(StudentProfile profile, SeekPost seek, MatchService.TeamInput team,
                              LocalDateTime now) {
        if (seek != null) {
            MatchService.SeekInput input = new MatchService.SeekInput(seek.getTargetCourseId(),
                    assembler.postSkills(PostType.SEEK, seek.getId()), seek.getExpectedRole(),
                    json.readStringList(seek.getTimeSlots()),
                    profile == null ? null : profile.grade(), profile == null ? null : profile.major(),
                    seek.getCreatedAt(), seek.getExpiresAt());
            return matchService.match(team, input, now, false);
        }
        return matchService.matchProfile(team,
                profile == null ? List.of() : profile.skills(),
                profile == null ? null : profile.grade(),
                profile == null ? null : profile.major(),
                profile == null ? List.of() : profile.timeSlots(),
                now);
    }
}
