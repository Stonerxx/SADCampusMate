package com.campusmate.post;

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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

/**
 * 「学生看团队」统一匹配（03 §8.4）：
 * 指定求组帖 → 最近有效同课程求组帖 → 个人资料（含默认时段）；source/上限随资料来源。
 */
@ExtendWith(MockitoExtension.class)
class StudentMatchServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 26, 12, 0);

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserSkillMapper userSkillMapper;
    @Mock
    private SeekPostMapper seekPostMapper;
    @Mock
    private PostAssembler assembler;

    private final JsonUtil json = new JsonUtil(new ObjectMapper());
    private final MatchService matchService = new MatchService();

    private StudentMatchService service;

    @BeforeEach
    void setUp() {
        service = new StudentMatchService(userMapper, userSkillMapper, seekPostMapper, assembler,
                matchService, json);
    }

    private MatchService.TeamInput team() {
        return new MatchService.TeamInput(1L, "2024级", "计算机科学与技术",
                List.of("Java"), "后端", List.of("MON_EVENING"),
                NOW.minusDays(1), NOW.plusDays(14));
    }

    private User userWithSlots(String timeSlots) {
        User u = new User();
        u.setId(2L);
        u.setGrade("2024级");
        u.setMajor("计算机科学与技术");
        u.setTimeSlots(timeSlots);
        return u;
    }

    private void mockProfile(User user, List<String> skills) {
        when(userMapper.selectBatchIds(anyCollection())).thenReturn(List.of(user));
        UserSkill us = new UserSkill();
        us.setUserId(user.getId());
        us.setSkillName(skills.get(0));
        when(userSkillMapper.selectList(any())).thenReturn(List.of(us));
    }

    private SeekPost seek(long id, long authorId, long courseId, SeekPostStatus status) {
        SeekPost s = new SeekPost();
        s.setId(id);
        s.setAuthorId(authorId);
        s.setTargetCourseId(courseId);
        s.setExpectedRole("后端");
        s.setTimeSlots("[\"MON_EVENING\"]");
        s.setStatus(status);
        s.setCreatedAt(NOW);
        s.setExpiresAt(NOW.plusDays(15));
        return s;
    }

    @Test
    void designatedSeekPostIsUsedAndOwnershipEnforced() {
        User user = userWithSlots(null);
        mockProfile(user, List.of("Java"));
        SeekPost seek = seek(7L, 2L, 1L, SeekPostStatus.ACTIVE);
        when(seekPostMapper.selectById(7L)).thenReturn(seek);
        when(assembler.postSkills(PostType.SEEK, 7L)).thenReturn(List.of("Java"));

        MatchDTO match = service.match(2L, 1L, team(), 7L, NOW);
        assertEquals("SEEK_POST", match.source());
        assertEquals(100, match.maxScore());
        assertEquals(30, match.facts().stream()
                .filter(f -> f.code().equals("COURSE_SAME")).findFirst().orElseThrow().weight());

        // 别人的求组帖 → 403
        when(seekPostMapper.selectById(8L)).thenReturn(seek(8L, 99L, 1L, SeekPostStatus.ACTIVE));
        BizException ex = assertThrows(BizException.class, () -> service.match(2L, 1L, team(), 8L, NOW));
        assertEquals(ErrorCode.FORBIDDEN, ex.getCode());
    }

    @Test
    void fallsBackToLatestValidSeekOfSameCourse() {
        User user = userWithSlots(null);
        mockProfile(user, List.of("Java"));
        when(seekPostMapper.selectList(any())).thenReturn(List.of(seek(9L, 2L, 1L, SeekPostStatus.ACTIVE)));
        when(assembler.postSkills(PostType.SEEK, 9L)).thenReturn(List.of("Java"));

        MatchDTO match = service.match(2L, 1L, team(), null, NOW);
        assertEquals("SEEK_POST", match.source());
        assertEquals(100, match.maxScore());
    }

    @Test
    void fallsBackToProfileWithDefaultSlots() {
        User user = userWithSlots("[\"MON_EVENING\"]");
        mockProfile(user, List.of("Java"));
        when(seekPostMapper.selectList(any())).thenReturn(List.of());

        MatchDTO match = service.match(2L, 1L, team(), null, NOW);
        assertEquals("PROFILE", match.source());
        assertEquals(50, match.maxScore());
        // 时间维度用个人默认时段：交集 1/并集 1 → 15
        assertEquals(15, match.facts().stream()
                .filter(f -> f.code().equals("TIME_OVERLAP")).findFirst().orElseThrow().weight());
    }

    @Test
    void fallsBackToProfileWithoutSlotsCapsAt35() {
        User user = userWithSlots(null);
        mockProfile(user, List.of("Java"));
        when(seekPostMapper.selectList(any())).thenReturn(List.of());

        MatchDTO match = service.match(2L, 1L, team(), null, NOW);
        assertEquals("PROFILE", match.source());
        assertEquals(35, match.maxScore());
    }
}
