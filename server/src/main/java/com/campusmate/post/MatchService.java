package com.campusmate.post;

import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.MatchFactDTO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 规则匹配（03-api-permissions-events.md §8）：确定性打分 + 可解释事实。
 * - 权重：课程 30 / 技能 25 / 角色 20 / 时间 15 / 年级专业 5 / 新鲜度 5，总分 100；
 * - 缺失字段按 0 分并在 facts 里说明（§8.2）；
 * - reason 用模板拼事实；LLM 只做「事实 → 一句话」的转写（AI 切片接入后换 reasonSource=LLM）；
 * - 分数只用于排序和解释，不参与自动通过/拒绝（AI-ACC-2）。
 */
@Service
public class MatchService {

    private static final Pattern SLOT_PATTERN = Pattern.compile("^(MON|TUE|WED|THU|FRI|SAT|SUN)_(AM|PM|EVENING)$");

    /** 招募帖侧匹配输入 */
    public record TeamInput(
            Long courseId, String targetGrade, String targetMajor,
            List<String> requiredSkills, String roleRequirements, List<String> timeSlots,
            LocalDateTime createdAt, LocalDateTime expiresAt) {
    }

    /** 求组帖（或个人资料）侧匹配输入 */
    public record SeekInput(
            Long courseId, List<String> skills, String expectedRole, List<String> timeSlots,
            String grade, String major, LocalDateTime createdAt, LocalDateTime expiresAt) {
    }

    /** 时间片枚举校验（01-domain-model.md §5） */
    public static boolean isValidSlot(String slot) {
        return slot != null && SLOT_PATTERN.matcher(slot).matches();
    }

    /** 招募帖的匹配输入；course 目标年级/专业可空（课程行不存在时）。 */
    public static TeamInput teamInput(com.campusmate.post.entity.TeamPost post, List<String> skills,
                                      List<String> slots, com.campusmate.course.entity.Course course) {
        return new TeamInput(post.getCourseId(),
                course == null ? null : course.getTargetGrade(),
                course == null ? null : course.getTargetMajor(),
                skills, post.getRoleRequirements(), slots, post.getCreatedAt(), post.getExpiresAt());
    }

    /** 招募帖 ↔ 求组帖匹配，新鲜度取求组帖（发起者看候选的方向） */
    public MatchDTO match(TeamInput team, SeekInput seek, LocalDateTime now) {
        return match(team, seek, now, true);
    }

    /**
     * @param freshOnSeek true=新鲜度取求组帖（发起者挑人）；false=取招募帖（学生挑团队/个人资料视角）
     */
    public MatchDTO match(TeamInput team, SeekInput seek, LocalDateTime now, boolean freshOnSeek) {
        List<MatchFactDTO> facts = new ArrayList<>();

        // 课程相同：30
        int courseScore;
        if (seek.courseId() == null) {
            courseScore = 0;
            facts.add(new MatchFactDTO("COURSE_SAME", 0, "无求组帖，未提供目标课程"));
        } else if (seek.courseId().equals(team.courseId())) {
            courseScore = 30;
            facts.add(new MatchFactDTO("COURSE_SAME", 30, "目标课程相同"));
        } else {
            courseScore = 0;
            facts.add(new MatchFactDTO("COURSE_SAME", 0, "目标课程不同"));
        }

        // 技能重叠：25 × |交集| / |要求技能|（招募帖视角，§8.2）
        List<String> required = team.requiredSkills() == null ? List.of() : team.requiredSkills();
        List<String> seekSkills = seek.skills() == null ? List.of() : seek.skills();
        int skillScore;
        if (required.isEmpty()) {
            skillScore = 0;
            facts.add(new MatchFactDTO("SKILL_OVERLAP", 0, "团队未填技能要求"));
        } else {
            int overlap = overlapCount(required, seekSkills);
            skillScore = (int) Math.round(25.0 * overlap / required.size());
            facts.add(new MatchFactDTO("SKILL_OVERLAP", skillScore, "技能匹配 " + overlap + "/" + required.size()));
        }

        // 角色匹配：20 / 10 / 0；未填写是「信息不足」，与填写后不匹配区分（03 §8.2）
        int roleScore = roleScore(team.roleRequirements(), seek.expectedRole());
        String roleDetail;
        if (!StringUtils.hasText(team.roleRequirements()) || !StringUtils.hasText(seek.expectedRole())) {
            roleDetail = "团队需求或期望角色未填写（信息不足）";
        } else {
            roleDetail = switch (roleScore) {
                case 20 -> "期望角色与团队需求一致";
                case 10 -> "期望角色与团队需求部分匹配";
                default -> "期望角色与团队需求不匹配";
            };
        }
        facts.add(new MatchFactDTO("ROLE_MATCH", roleScore, roleDetail));

        // 时间重叠：15 × Jaccard
        List<String> teamSlots = team.timeSlots() == null ? List.of() : team.timeSlots();
        List<String> seekSlots = seek.timeSlots() == null ? List.of() : seek.timeSlots();
        int timeScore;
        if (teamSlots.isEmpty() || seekSlots.isEmpty()) {
            timeScore = 0;
            facts.add(new MatchFactDTO("TIME_OVERLAP", 0, "可用时间未填写"));
        } else {
            int overlap = overlapCount(teamSlots, seekSlots);
            timeScore = (int) Math.round(15 * jaccard(teamSlots, seekSlots));
            facts.add(new MatchFactDTO("TIME_OVERLAP", timeScore,
                    overlap > 0 ? "可用时间有 " + overlap + " 个交集" : "可用时间暂无交集"));
        }

        // 年级/专业：5 / 2 / 0（课程目标 vs 学生资料）
        int gradeScore;
        if (team.targetGrade() == null && team.targetMajor() == null) {
            gradeScore = 0;
            facts.add(new MatchFactDTO("GRADE_MAJOR", 0, "课程未设置目标年级/专业"));
        } else {
            boolean gradeOk = team.targetGrade() != null && team.targetGrade().equals(seek.grade());
            boolean majorOk = team.targetMajor() != null && team.targetMajor().equals(seek.major());
            gradeScore = gradeOk && majorOk ? 5 : gradeOk || majorOk ? 2 : 0;
            facts.add(new MatchFactDTO("GRADE_MAJOR", gradeScore, switch (gradeScore) {
                case 5 -> "年级/专业与课程目标一致";
                case 2 -> "年级/专业部分匹配";
                default -> "年级/专业未匹配";
            }));
        }

        // 新鲜度：5 × (1 - 已过天数/有效期天数)，夹在 0–5；补列事实保证明细合计=总分（03 §8.2）
        LocalDateTime created = freshOnSeek ? seek.createdAt() : team.createdAt();
        LocalDateTime expires = freshOnSeek ? seek.expiresAt() : team.expiresAt();
        int freshScore = freshnessScore(created, expires, now);
        facts.add(new MatchFactDTO("FRESHNESS", freshScore,
                freshScore > 0 ? "帖子较新" : "帖子发布较早，新鲜度较低"));

        int score = Math.min(100, courseScore + skillScore + roleScore + timeScore + gradeScore + freshScore);
        String reason = buildReason(facts);
        return new MatchDTO(score, facts, reason, "TEMPLATE",
                MatchDTO.SOURCE_SEEK_POST, 100);
    }

    /**
     * 个人资料视角的简化匹配（03 §8.4）：没有求组帖时，用技能 + 年级/专业 + 个人默认时段计算；
     * 课程/角色按 0 分并在 facts 里说明「信息不足」。
     * 满分上限：无默认时段 35 / 有默认时段 50（source=PROFILE）。
     */
    public MatchDTO matchProfile(TeamInput team, List<String> skills, String grade, String major,
                                 List<String> timeSlots, LocalDateTime now) {
        MatchDTO match = match(team, new SeekInput(null, skills, null, timeSlots, grade, major, null, null),
                now, false);
        return new MatchDTO(match.score(), match.facts(), match.reason(), match.reasonSource(),
                MatchDTO.SOURCE_PROFILE, MatchDTO.profileMaxScore(timeSlots != null && !timeSlots.isEmpty()));
    }

    private static int roleScore(String roleRequirements, String expectedRole) {
        String rr = roleRequirements == null ? "" : roleRequirements.trim().toLowerCase();
        String er = expectedRole == null ? "" : expectedRole.trim().toLowerCase();
        if (rr.isEmpty() || er.isEmpty()) {
            return 0;
        }
        if (rr.contains(er) || er.contains(rr)) {
            return 20;
        }
        for (String token : er.split("[^\\p{IsHan}a-z0-9+#.]+")) {
            if (token.length() >= 2 && !token.matches("[0-9.]+") && rr.contains(token)) {
                return 10;
            }
        }
        return 0;
    }

    static int overlapCount(Collection<String> a, Collection<String> b) {
        Set<String> sb = new HashSet<>(b);
        int count = 0;
        for (String item : new HashSet<>(a)) {
            if (sb.contains(item)) {
                count++;
            }
        }
        return count;
    }

    static double jaccard(Collection<String> a, Collection<String> b) {
        Set<String> sa = new HashSet<>(a);
        Set<String> sb = new HashSet<>(b);
        Set<String> union = new HashSet<>(sa);
        union.addAll(sb);
        if (union.isEmpty()) {
            return 0;
        }
        return (double) overlapCount(sa, sb) / union.size();
    }

    static int freshnessScore(LocalDateTime createdAt, LocalDateTime expiresAt, LocalDateTime now) {
        if (createdAt == null || expiresAt == null || !expiresAt.isAfter(createdAt)) {
            return 0;
        }
        double validityDays = Duration.between(createdAt, expiresAt).toMinutes() / 1440.0;
        double elapsedDays = Math.max(0, Duration.between(createdAt, now).toMinutes() / 1440.0);
        double score = 5 * (1 - elapsedDays / validityDays);
        return (int) Math.round(Math.max(0, Math.min(5, score)));
    }

    private static String buildReason(List<MatchFactDTO> facts) {
        List<String> positives = facts.stream().filter(f -> f.weight() > 0).map(MatchFactDTO::detail).toList();
        if (positives.isEmpty()) {
            return "匹配信息还不多，建议先看看课程和技能是否合适。";
        }
        return "你们" + String.join("；", positives) + "。";
    }
}
