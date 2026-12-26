package com.campusmate.post;

import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.MatchFactDTO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则匹配（03-api-permissions-events.md §8.2）：权重与事实逐项核对。
 * 权重：课程 30 / 技能 25 / 角色 20 / 时间 15 / 年级专业 5 / 新鲜度 5。
 */
class MatchServiceTest {

    private final MatchService service = new MatchService();

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 17, 12, 0);

    private MatchService.TeamInput team() {
        return new MatchService.TeamInput(1L, "2024级", "计算机科学与技术",
                List.of("Java", "Spring Boot", "MySQL", "Redis"),
                "后端 1 人，熟悉 Spring Boot / MySQL",
                List.of("MON_EVENING", "WED_EVENING", "SAT_AM"),
                NOW.minusDays(1), NOW.plusDays(14));
    }

    private MatchService.SeekInput seek() {
        return new MatchService.SeekInput(1L,
                List.of("Java", "Spring Boot", "MySQL"),
                "后端",
                List.of("MON_EVENING", "SAT_AM"),
                "2024级", "计算机科学与技术",
                NOW, NOW.plusDays(15));
    }

    private Map<String, MatchFactDTO> facts(MatchDTO match) {
        return match.facts().stream().collect(Collectors.toMap(MatchFactDTO::code, Function.identity()));
    }

    @Test
    void fullMatchScoresEveryDimension() {
        MatchDTO match = service.match(team(), seek(), NOW);
        // 30 + round(25*3/4=18.75→19) + 20 + round(15*2/3=10) + 5 + 5(刚发布) = 89
        assertEquals(89, match.score());
        Map<String, MatchFactDTO> facts = facts(match);
        assertEquals(30, facts.get("COURSE_SAME").weight());
        assertEquals(19, facts.get("SKILL_OVERLAP").weight());
        assertEquals("技能匹配 3/4", facts.get("SKILL_OVERLAP").detail());
        assertEquals(20, facts.get("ROLE_MATCH").weight());
        assertEquals(10, facts.get("TIME_OVERLAP").weight());
        assertEquals("可用时间有 2 个交集", facts.get("TIME_OVERLAP").detail());
        assertEquals(5, facts.get("GRADE_MAJOR").weight());
        assertEquals(5, facts.get("FRESHNESS").weight());
        assertEquals("TEMPLATE", match.reasonSource());
        assertEquals("SEEK_POST", match.source());
        assertEquals(100, match.maxScore());
        assertTrue(match.reason().contains("目标课程相同"));
        assertTrue(match.reason().contains("；"));
        // 明细合计 == 总分（03 §8.2）
        assertEquals(match.score(),
                match.facts().stream().mapToInt(MatchFactDTO::weight).sum());
    }

    @Test
    void crossCourseGetsZero() {
        MatchDTO match = service.match(team(),
                new MatchService.SeekInput(2L, List.of("Java"), "后端",
                        List.of("MON_EVENING"), "2024级", "计算机科学与技术",
                        NOW, NOW.plusDays(15)), NOW);
        assertEquals(0, facts(match).get("COURSE_SAME").weight());
        assertEquals("目标课程不同", facts(match).get("COURSE_SAME").detail());
    }

    @Test
    void missingFieldsScoreZeroWithInfoNote() {
        MatchDTO match = service.match(team(),
                new MatchService.SeekInput(1L, List.of(), null, List.of(),
                        null, null, NOW, NOW.plusDays(15)), NOW);
        Map<String, MatchFactDTO> facts = facts(match);
        assertEquals(0, facts.get("SKILL_OVERLAP").weight());
        assertEquals(0, facts.get("ROLE_MATCH").weight());
        // 未填写是「信息不足」，与实际不匹配区分（PR #7）
        assertEquals("团队需求或期望角色未填写（信息不足）", facts.get("ROLE_MATCH").detail());
        assertEquals(0, facts.get("TIME_OVERLAP").weight());
        assertEquals("可用时间未填写", facts.get("TIME_OVERLAP").detail());
        assertEquals(0, facts.get("GRADE_MAJOR").weight());
        // 课程仍相同，reason 只含课程这一条正向事实
        assertTrue(match.reason().contains("目标课程相同"));
        assertFalse(match.reason().contains("技能匹配"));
    }

    @Test
    void roleMismatchDiffersFromMissingRole() {
        MatchDTO mismatch = service.match(team(),
                new MatchService.SeekInput(1L, List.of("Java"), "测试", List.of(),
                        null, null, NOW, NOW.plusDays(15)), NOW);
        assertEquals("期望角色与团队需求不匹配", facts(mismatch).get("ROLE_MATCH").detail());

        MatchDTO missing = service.match(team(),
                new MatchService.SeekInput(1L, List.of("Java"), null, List.of(),
                        null, null, NOW, NOW.plusDays(15)), NOW);
        assertEquals("团队需求或期望角色未填写（信息不足）", facts(missing).get("ROLE_MATCH").detail());
    }

    @Test
    void partialRoleMatchGetsTen() {
        MatchDTO match = service.match(
                new MatchService.TeamInput(1L, null, null, List.of("Java"), "需要前端或全栈", List.of(),
                        NOW.minusDays(1), NOW.plusDays(14)),
                new MatchService.SeekInput(1L, List.of("Java"), "前端 测试", List.of(),
                        null, null, NOW, NOW.plusDays(15)), NOW);
        assertEquals(10, facts(match).get("ROLE_MATCH").weight());
    }

    @Test
    void gradeMajorPartialMatchGetsTwo() {
        MatchDTO match = service.match(team(),
                new MatchService.SeekInput(1L, List.of("Java"), "后端", List.of("MON_EVENING"),
                        "2024级", "软件工程", NOW, NOW.plusDays(15)), NOW);
        assertEquals(2, facts(match).get("GRADE_MAJOR").weight());
        assertEquals("年级/专业部分匹配", facts(match).get("GRADE_MAJOR").detail());
    }

    @Test
    void expiredPostFreshnessClampsToZero() {
        MatchDTO match = service.match(team(),
                new MatchService.SeekInput(1L, List.of("Java"), "后端", List.of("MON_EVENING"),
                        null, null, NOW.minusDays(20), NOW.minusDays(5)), NOW);
        // 过期后 freshness=0；总分不超 100
        assertTrue(match.score() <= 100);
        assertTrue(match.score() < 89);
    }

    @Test
    void profileMatchMarksMissingCourse() {
        MatchDTO match = service.matchProfile(team(), List.of("Java"), "2024级", "计算机科学与技术",
                List.of(), NOW);
        Map<String, MatchFactDTO> facts = facts(match);
        assertEquals(0, facts.get("COURSE_SAME").weight());
        assertEquals("无求组帖，未提供目标课程", facts.get("COURSE_SAME").detail());
        assertEquals(5, facts.get("GRADE_MAJOR").weight());
        assertEquals("PROFILE", match.source());
        assertEquals(35, match.maxScore());
    }

    @Test
    void profileMatchWithDefaultSlotsScoresTimeAndRaisesCap() {
        MatchDTO match = service.matchProfile(team(), List.of("Java"), "2024级", "计算机科学与技术",
                List.of("MON_EVENING", "SAT_AM"), NOW);
        // 时间 Jaccard 2/3 → round(10)=10；上限升到 50（03 §8.4）
        assertEquals(10, facts(match).get("TIME_OVERLAP").weight());
        assertEquals("PROFILE", match.source());
        assertEquals(50, match.maxScore());
    }

    @Test
    void slotValidation() {
        assertTrue(MatchService.isValidSlot("MON_AM"));
        assertTrue(MatchService.isValidSlot("SUN_EVENING"));
        assertFalse(MatchService.isValidSlot("MON_MORNING"));
        assertFalse(MatchService.isValidSlot("MON"));
        assertFalse(MatchService.isValidSlot("mon_am"));
        assertFalse(MatchService.isValidSlot(null));
    }

    @Test
    void jaccardBasics() {
        assertEquals(0.0, MatchService.jaccard(List.of(), List.of()), 1e-9);
        assertEquals(1.0, MatchService.jaccard(List.of("MON_AM"), List.of("MON_AM")), 1e-9);
        assertEquals(2.0 / 3.0, MatchService.jaccard(
                List.of("MON_AM", "TUE_AM", "WED_AM"), List.of("MON_AM", "TUE_AM")), 1e-9);
        assertEquals(0.0, MatchService.jaccard(List.of("MON_AM"), List.of("TUE_AM")), 1e-9);
    }
}
