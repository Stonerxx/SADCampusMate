package com.campusmate.recruit;

import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.message.MessageService;
import com.campusmate.post.PostAssembler;
import com.campusmate.post.StudentMatchService;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.MatchFactDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.TeamPostStatus;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.recruit.dto.ApplicationDTO;
import com.campusmate.recruit.entity.Application;
import com.campusmate.recruit.enums.ApplicationStatus;
import com.campusmate.recruit.mapper.ApplicationMapper;
import com.campusmate.recruit.mapper.InvitationMapper;
import com.campusmate.recruit.mapper.MembershipMapper;
import com.campusmate.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

/**
 * 申请审核列表（UC-10）：申请人技能批量加载（PR #7 修复）+ 匹配度同口径返回。
 */
@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    @Mock
    private ApplicationMapper applicationMapper;
    @Mock
    private InvitationMapper invitationMapper;
    @Mock
    private MembershipMapper membershipMapper;
    @Mock
    private TeamPostMapper teamPostMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private CourseMapper courseMapper;
    @Mock
    private PostAssembler assembler;
    @Mock
    private StudentMatchService studentMatchService;
    @Mock
    private MessageService messageService;
    @Mock
    private ContentSafetyService contentSafety;

    private final JsonUtil json = new JsonUtil(new ObjectMapper());

    private ApplicationService service;

    @BeforeEach
    void setUp() {
        service = new ApplicationService(applicationMapper, invitationMapper, membershipMapper,
                teamPostMapper, userMapper, courseMapper, assembler, studentMatchService,
                messageService, contentSafety, json);
    }

    private TeamPost post() {
        TeamPost post = new TeamPost();
        post.setId(1L);
        post.setAuthorId(100L);
        post.setCourseId(10L);
        post.setTitle("数据库课程设计组队");
        post.setTimeSlots("[\"MON_EVENING\"]");
        post.setStatus(TeamPostStatus.RECRUITING);
        post.setCreatedAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        post.setExpiresAt(LocalDateTime.of(2027, 1, 4, 10, 0));
        return post;
    }

    private Application app(long id, long applicantId) {
        Application app = new Application();
        app.setId(id);
        app.setTeamPostId(1L);
        app.setApplicantId(applicantId);
        app.setReason("想加入");
        app.setExpectedRole("后端");
        app.setStatus(ApplicationStatus.PENDING);
        app.setCreatedAt(LocalDateTime.of(2026, 12, 25, 9, 0));
        return app;
    }

    @Test
    void listForPostLoadsSkillsAndMatch() {
        when(teamPostMapper.selectById(1L)).thenReturn(post());
        when(applicationMapper.selectList(any())).thenReturn(List.of(app(1L, 2L), app(2L, 3L)));

        // 申请人公开信息带技能（修复前为 List.of()）
        when(assembler.users(anyCollection())).thenReturn(Map.of(
                2L, new PublicUserDTO(2L, "小明", null, "2024级", "计算机科学与技术", List.of("Java", "MySQL")),
                3L, new PublicUserDTO(3L, "小红", null, "2023级", "软件工程", List.of("Vue"))));
        when(assembler.postSkills(PostType.TEAM, 1L)).thenReturn(List.of("Java"));
        Course course = new Course();
        course.setId(10L);
        course.setTargetGrade("2024级");
        course.setTargetMajor("计算机科学与技术");
        when(courseMapper.selectById(10L)).thenReturn(course);

        when(studentMatchService.profiles(anyCollection())).thenReturn(Map.of(
                2L, new StudentMatchService.StudentProfile("2024级", "计算机科学与技术", List.of("Java", "MySQL"), List.of()),
                3L, new StudentMatchService.StudentProfile("2023级", "软件工程", List.of("Vue"), List.of())));
        when(studentMatchService.latestValidSeekByAuthor(anyCollection(), any(Long.class), any()))
                .thenReturn(Map.of());
        MatchDTO match = new MatchDTO(77, List.of(new MatchFactDTO("COURSE_SAME", 30, "目标课程相同")),
                "reason", "TEMPLATE", "PROFILE", 35);
        when(studentMatchService.matchWith(any(), any(), any(), any())).thenReturn(match);

        List<ApplicationDTO> result = service.listForPost(100L, 1L);
        assertEquals(2, result.size());
        assertEquals(List.of("Java", "MySQL"), result.get(0).applicant().skills());
        assertNotNull(result.get(0).match());
        assertEquals(77, result.get(0).match().score());
        assertEquals("PROFILE", result.get(0).match().source());
        assertEquals(35, result.get(0).match().maxScore());
        assertEquals("后端", result.get(0).expectedRole());
    }

    @Test
    void listForPostRejectsNonAuthor() {
        when(teamPostMapper.selectById(1L)).thenReturn(post());
        com.campusmate.common.error.BizException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.campusmate.common.error.BizException.class, () -> service.listForPost(999L, 1L));
        assertEquals(com.campusmate.common.error.ErrorCode.FORBIDDEN, ex.getCode());
    }
}
