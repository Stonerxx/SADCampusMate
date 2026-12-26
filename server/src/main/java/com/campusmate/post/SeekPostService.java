package com.campusmate.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.message.MessageService;
import com.campusmate.message.enums.MessageType;
import com.campusmate.post.dto.CreateSeekPostRequest;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.PatchSeekPostRequest;
import com.campusmate.post.dto.PostSummaryDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.dto.SeekListQuery;
import com.campusmate.post.dto.SeekPostDetailDTO;
import com.campusmate.post.entity.PostSkill;
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.SeekPostStatus;
import com.campusmate.post.mapper.PostSkillMapper;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 个人求组帖（UC-06/08/11）：
 * - targetCourseId + timeSlots 必填（D3/BR-26）；技能 ≥1（D2）；
 * - 状态机见 02-state-machines.md §3；求组帖不锁定对方流程——
 *   已发出的 PENDING 邀请在帖子 PAUSED/CLOSED/EXPIRED 后仍可处理（§3.1）；
 * - accept_invitation 只拦新邀请。
 */
@Service
public class SeekPostService {

    private static final Logger log = LoggerFactory.getLogger(SeekPostService.class);

    private static final Set<Integer> VALIDITY_DAYS = Set.of(7, 15, 30);

    private final SeekPostMapper seekPostMapper;
    private final TeamPostMapper teamPostMapper;
    private final PostSkillMapper postSkillMapper;
    private final CourseMapper courseMapper;
    private final UserMapper userMapper;
    private final PostAssembler assembler;
    private final MatchService matchService;
    private final MessageService messageService;
    private final ContentSafetyService contentSafety;
    private final JsonUtil json;

    public SeekPostService(SeekPostMapper seekPostMapper, TeamPostMapper teamPostMapper,
                           PostSkillMapper postSkillMapper, CourseMapper courseMapper,
                           UserMapper userMapper, PostAssembler assembler, MatchService matchService,
                           MessageService messageService, ContentSafetyService contentSafety, JsonUtil json) {
        this.seekPostMapper = seekPostMapper;
        this.teamPostMapper = teamPostMapper;
        this.postSkillMapper = postSkillMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.assembler = assembler;
        this.matchService = matchService;
        this.messageService = messageService;
        this.contentSafety = contentSafety;
        this.json = json;
    }

    // ============================== 发布 ==============================

    @Transactional
    public PostSummaryDTO create(long userId, CreateSeekPostRequest req) {
        contentSafety.check(req.title(), "title");
        contentSafety.check(req.intro(), "intro");
        contentSafety.check(req.expectedRole(), "expectedRole");
        assembler.requireActiveCourse(req.targetCourseId());

        if (!VALIDITY_DAYS.contains(req.validityDays())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "有效期只能是 7/15/30 天");
        }
        List<String> slots = normalizeSlots(req.timeSlots());
        if (slots.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "至少选择一个可用时间片（BR-26）");
        }
        List<String> skills = normalizeSkills(req.skills());
        if (skills.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "至少填写一个技能标签（D2）");
        }

        SeekPost post = new SeekPost();
        post.setAuthorId(userId);
        post.setTargetCourseId(req.targetCourseId());
        post.setTitle(req.title().trim());
        post.setIntro(req.intro().trim());
        post.setExpectedRole(req.expectedRole().trim());
        post.setTimeSlots(json.write(slots));
        post.setAcceptInvitation(req.acceptInvitation());
        post.setExpiresAt(LocalDateTime.now().plusDays(req.validityDays()));
        post.setStatus(SeekPostStatus.ACTIVE);
        post.setVersion(0);
        seekPostMapper.insert(post);

        for (String skill : skills) {
            PostSkill ps = new PostSkill();
            ps.setPostType(PostType.SEEK);
            ps.setPostId(post.getId());
            ps.setSkillName(skill);
            postSkillMapper.insert(ps);
        }
        log.info("发布求组帖 id={} author={} course={}", post.getId(), userId, req.targetCourseId());
        return toSummary(post, assembler.user(userId), skills, slots, null);
    }

    // ============================== 列表 ==============================

    /**
     * @param teamPostId 发起者视角：带自己的招募帖 id 返回匹配分（03 §8.4）
     */
    public PageResult<PostSummaryDTO> list(SeekListQuery q, Long viewerId, Long teamPostId) {
        TeamPost teamPost = null;
        if (teamPostId != null) {
            teamPost = teamPostMapper.selectById(teamPostId);
            if (teamPost == null || viewerId == null || !teamPost.getAuthorId().equals(viewerId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "只能用自己的招募帖计算匹配");
            }
        }
        SeekPostStatus status = parseStatus(q.status());
        LambdaQueryWrapper<SeekPost> qw = new LambdaQueryWrapper<SeekPost>()
                .eq(SeekPost::getStatus, status)
                .eq(q.courseId() != null, SeekPost::getTargetCourseId, q.courseId())
                .eq(StringUtils.hasText(q.expectedRole()), SeekPost::getExpectedRole, trimToNull(q.expectedRole()))
                .eq(Boolean.TRUE.equals(q.acceptInvitation()), SeekPost::getAcceptInvitation, true);

        if (StringUtils.hasText(q.grade()) || StringUtils.hasText(q.major())) {
            List<Long> authorIds = userMapper.selectList(new LambdaQueryWrapper<User>()
                            .eq(StringUtils.hasText(q.grade()), User::getGrade, trimToNull(q.grade()))
                            .eq(StringUtils.hasText(q.major()), User::getMajor, trimToNull(q.major())))
                    .stream().map(User::getId).toList();
            if (authorIds.isEmpty()) {
                return PageResult.of(new Page<SeekPost>(q.page(), q.size()), List.of());
            }
            qw.in(SeekPost::getAuthorId, authorIds);
        }
        if (StringUtils.hasText(q.skill())) {
            List<Long> postIds = postSkillMapper.selectList(new LambdaQueryWrapper<PostSkill>()
                            .eq(PostSkill::getPostType, PostType.SEEK)
                            .eq(PostSkill::getSkillName, q.skill().trim()))
                    .stream().map(PostSkill::getPostId).toList();
            if (postIds.isEmpty()) {
                return PageResult.of(new Page<SeekPost>(q.page(), q.size()), List.of());
            }
            qw.in(SeekPost::getId, postIds);
        }
        if (StringUtils.hasText(q.timeSlot())) {
            // time_slots 为 JSON 数组文本，用包含匹配定位元素
            qw.like(SeekPost::getTimeSlots, "\"" + q.timeSlot().trim() + "\"");
        }
        if (StringUtils.hasText(q.q())) {
            String keyword = q.q().trim();
            List<Long> courseIds = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                            .like(Course::getName, keyword)).stream().map(Course::getId).toList();
            // keyword 不搜 intro（自我介绍），契约 §2.3 注
            qw.and(w -> w.like(SeekPost::getTitle, keyword)
                    .or().like(SeekPost::getExpectedRole, keyword)
                    .or(!courseIds.isEmpty(), w2 -> w2.in(SeekPost::getTargetCourseId, courseIds)));
        }
        if ("deadlineAsc".equals(q.sort())) {
            qw.orderByAsc(SeekPost::getExpiresAt);
        } else {
            qw.orderByDesc(SeekPost::getCreatedAt).orderByDesc(SeekPost::getId);
        }

        Page<SeekPost> page = seekPostMapper.selectPage(new Page<>(q.page(), q.size()), qw);
        List<PostSummaryDTO> items = new ArrayList<>();
        if (!page.getRecords().isEmpty()) {
            List<Long> ids = page.getRecords().stream().map(SeekPost::getId).toList();
            Map<Long, List<String>> skillsMap = assembler.postSkills(PostType.SEEK, ids);
            Map<Long, PublicUserDTO> authors = assembler.users(
                    page.getRecords().stream().map(SeekPost::getAuthorId).distinct().toList());
            for (SeekPost p : page.getRecords()) {
                List<String> skills = skillsMap.getOrDefault(p.getId(), List.of());
                List<String> slots = json.readStringList(p.getTimeSlots());
                Integer matchScore = null;
                String matchSource = null;
                Integer matchMax = null;
                if (teamPost != null) {
                    MatchDTO m = match(teamPost, p, skills, slots);
                    matchScore = m.score();
                    matchSource = m.source();
                    matchMax = m.maxScore();
                }
                items.add(new PostSummaryDTO(p.getId(), "SEEK", p.getTitle(), null, p.getTargetCourseId(),
                        assembler.course(p.getTargetCourseId()), authors.get(p.getAuthorId()), skills, slots,
                        null, 0, 0, null, p.getExpiresAt(), p.getStatus().name(),
                        matchScore, matchSource, matchMax, p.getCreatedAt()));
            }
        }
        return PageResult.of(page, items);
    }

    // ============================== 详情 ==============================

    public SeekPostDetailDTO detail(long id, Long viewerId, Long teamPostId) {
        SeekPost post = requirePost(id);
        PublicUserDTO author = assembler.user(post.getAuthorId());
        List<String> skills = assembler.postSkills(PostType.SEEK, id);
        List<String> slots = json.readStringList(post.getTimeSlots());
        boolean isAuthor = viewerId != null && viewerId.equals(post.getAuthorId());

        MatchDTO match = null;
        if (teamPostId != null && viewerId != null) {
            TeamPost teamPost = teamPostMapper.selectById(teamPostId);
            if (teamPost == null || !teamPost.getAuthorId().equals(viewerId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "只能用自己的招募帖计算匹配");
            }
            match = match(teamPost, post, skills, slots);
        }
        boolean canInvite = !isAuthor && post.getStatus() == SeekPostStatus.ACTIVE
                && Boolean.TRUE.equals(post.getAcceptInvitation());

        return new SeekPostDetailDTO(post.getId(), "SEEK", post.getTitle(), post.getTargetCourseId(),
                assembler.course(post.getTargetCourseId()), author, skills, slots, post.getExpiresAt(),
                post.getStatus().name(), post.getCreatedAt(), post.getIntro(), post.getExpectedRole(),
                Boolean.TRUE.equals(post.getAcceptInvitation()), match, isAuthor, canInvite);
    }

    // ============================== 编辑与状态机 ==============================

    /** 编辑内容/有效期/开关（仅 ACTIVE 状态；03 §2.4） */
    @Transactional
    public SeekPostDetailDTO patch(long userId, long id, PatchSeekPostRequest req) {
        contentSafety.check(req.title(), "title");
        contentSafety.check(req.intro(), "intro");
        contentSafety.check(req.expectedRole(), "expectedRole");
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);

        LambdaUpdateWrapper<SeekPost> uw = new LambdaUpdateWrapper<SeekPost>()
                .eq(SeekPost::getId, id)
                .eq(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .set(SeekPost::getUpdatedAt, LocalDateTime.now());
        uw.setSql("version = version + 1");
        if (StringUtils.hasText(req.title())) {
            uw.set(SeekPost::getTitle, req.title().trim());
        }
        if (StringUtils.hasText(req.intro())) {
            uw.set(SeekPost::getIntro, req.intro().trim());
        }
        if (StringUtils.hasText(req.expectedRole())) {
            uw.set(SeekPost::getExpectedRole, req.expectedRole().trim());
        }
        if (req.acceptInvitation() != null) {
            uw.set(SeekPost::getAcceptInvitation, req.acceptInvitation());
        }
        if (req.timeSlots() != null) {
            List<String> slots = normalizeSlots(req.timeSlots());
            if (slots.isEmpty()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "至少选择一个可用时间片（BR-26）");
            }
            uw.set(SeekPost::getTimeSlots, json.write(slots));
        }
        if (req.expiresAt() != null) {
            if (!req.expiresAt().isAfter(LocalDateTime.now())) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "有效期必须晚于当前时间");
            }
            uw.set(SeekPost::getExpiresAt, req.expiresAt());
        }
        if (req.skills() != null) {
            List<String> skills = normalizeSkills(req.skills());
            if (skills.isEmpty()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "至少填写一个技能标签（D2）");
            }
            postSkillMapper.delete(new LambdaQueryWrapper<PostSkill>()
                    .eq(PostSkill::getPostType, PostType.SEEK)
                    .eq(PostSkill::getPostId, id));
            for (String skill : skills) {
                PostSkill ps = new PostSkill();
                ps.setPostType(PostType.SEEK);
                ps.setPostId(id);
                ps.setSkillName(skill);
                postSkillMapper.insert(ps);
            }
        }
        int rows = seekPostMapper.update(null, uw);
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有有效的求组帖可以编辑");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public SeekPostDetailDTO pause(long userId, long id) {
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);
        if (transition(id, SeekPostStatus.ACTIVE, SeekPostStatus.PAUSED) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有有效的求组帖可以暂停");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public SeekPostDetailDTO resume(long userId, long id) {
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);
        if (!post.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "求组帖已到期，请重新发布");
        }
        if (transition(id, SeekPostStatus.PAUSED, SeekPostStatus.ACTIVE) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有暂停中的求组帖可以恢复");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public SeekPostDetailDTO close(long userId, long id) {
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);
        if (transition(id, SeekPostStatus.ACTIVE, SeekPostStatus.CLOSED) == 0
                && transition(id, SeekPostStatus.PAUSED, SeekPostStatus.CLOSED) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前状态不允许关闭");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public SeekPostDetailDTO reopen(long userId, long id) {
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);
        if (!post.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "求组帖已到期，请重新发布");
        }
        if (transition(id, SeekPostStatus.CLOSED, SeekPostStatus.ACTIVE) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有已关闭的求组帖可以重新打开");
        }
        return detail(id, userId, null);
    }

    /** 重新发布（EXPIRED → ACTIVE，重置同一帖，保留内容） */
    @Transactional
    public SeekPostDetailDTO republish(long userId, long id, int validityDays) {
        SeekPost post = requirePost(id);
        requireAuthor(post, userId);
        if (!VALIDITY_DAYS.contains(validityDays)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "有效期只能是 7/15/30 天");
        }
        int rows = seekPostMapper.update(null, new LambdaUpdateWrapper<SeekPost>()
                .eq(SeekPost::getId, id)
                .eq(SeekPost::getStatus, SeekPostStatus.EXPIRED)
                .set(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .set(SeekPost::getExpiresAt, LocalDateTime.now().plusDays(validityDays))
                .set(SeekPost::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有已过期的求组帖可以重新发布");
        }
        return detail(id, userId, null);
    }

    // ============================== 匹配（供本服务与邀请候选共用） ==============================

    /** 招募帖 vs 求组帖匹配；新鲜度取求组帖（发起者挑人的方向） */
    public MatchDTO match(TeamPost teamPost, SeekPost seekPost, List<String> seekSkills, List<String> seekSlots) {
        User author = userMapper.selectById(seekPost.getAuthorId());
        Course course = courseMapper.selectById(teamPost.getCourseId());
        MatchService.TeamInput team = new MatchService.TeamInput(teamPost.getCourseId(),
                course == null ? null : course.getTargetGrade(),
                course == null ? null : course.getTargetMajor(),
                assembler.postSkills(PostType.TEAM, teamPost.getId()),
                teamPost.getRoleRequirements(), json.readStringList(teamPost.getTimeSlots()),
                teamPost.getCreatedAt(), teamPost.getExpiresAt());
        MatchService.SeekInput seek = new MatchService.SeekInput(seekPost.getTargetCourseId(),
                seekSkills, seekPost.getExpectedRole(), seekSlots,
                author == null ? null : author.getGrade(), author == null ? null : author.getMajor(),
                seekPost.getCreatedAt(), seekPost.getExpiresAt());
        return matchService.match(team, seek, LocalDateTime.now(), true);
    }

    // ============================== 定时任务（内部，X-JOB-TOKEN） ==============================

    /**
     * 过期流转（幂等，03 §2.6 /internal/jobs/expire-posts）：
     * ACTIVE/PAUSED 且已过有效期 → EXPIRED 并通知作者。
     * 求组帖过期不失效已发邀请——被邀请人仍可处理（02-state-machines.md §3.1）。
     */
    @Transactional
    public int expireOverdue(LocalDateTime now) {
        List<SeekPost> overdue = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .in(SeekPost::getStatus, SeekPostStatus.ACTIVE, SeekPostStatus.PAUSED)
                .lt(SeekPost::getExpiresAt, now));
        int count = 0;
        for (SeekPost post : overdue) {
            int rows = seekPostMapper.update(null, new LambdaUpdateWrapper<SeekPost>()
                    .eq(SeekPost::getId, post.getId())
                    .in(SeekPost::getStatus, SeekPostStatus.ACTIVE, SeekPostStatus.PAUSED)
                    .set(SeekPost::getStatus, SeekPostStatus.EXPIRED)
                    .set(SeekPost::getUpdatedAt, now));
            if (rows == 0) {
                continue;
            }
            messageService.create(post.getAuthorId(), MessageType.POST_EXPIRED,
                    "求组帖已过期", "《" + post.getTitle() + "》已过有效期，如有需要可重新发布",
                    Map.of("seekPostId", post.getId()));
            count++;
        }
        if (count > 0) {
            log.info("过期求组帖流转 {} 条", count);
        }
        return count;
    }

    /** 到期提醒（幂等）：24 小时内到期且未提醒 → POST_EXPIRING 消息 + 打标。 */
    @Transactional
    public int remindExpiring(LocalDateTime now) {
        List<SeekPost> expiring = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .in(SeekPost::getStatus, SeekPostStatus.ACTIVE, SeekPostStatus.PAUSED)
                .isNull(SeekPost::getExpiryRemindedAt)
                .gt(SeekPost::getExpiresAt, now)
                .le(SeekPost::getExpiresAt, now.plusDays(1)));
        int count = 0;
        for (SeekPost post : expiring) {
            int rows = seekPostMapper.update(null, new LambdaUpdateWrapper<SeekPost>()
                    .eq(SeekPost::getId, post.getId())
                    .isNull(SeekPost::getExpiryRemindedAt)
                    .set(SeekPost::getExpiryRemindedAt, now));
            if (rows == 0) {
                continue;
            }
            messageService.create(post.getAuthorId(), MessageType.POST_EXPIRING,
                    "求组帖即将过期", "《" + post.getTitle() + "》将于 24 小时内过期，如需继续找队伍请提前续期",
                    Map.of("seekPostId", post.getId()));
            count++;
        }
        return count;
    }

    // ============================== 内部工具 ==============================

    SeekPost requirePost(long id) {
        SeekPost post = seekPostMapper.selectById(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "求组帖不存在");
        }
        return post;
    }

    private void requireAuthor(SeekPost post, long userId) {
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以执行此操作");
        }
    }

    /** AI 润色前置校验：帖子存在且为作者（供 AIService 复用，03 §2.4）。 */
    public void requireAuthor(long postId, long userId) {
        requireAuthor(requirePost(postId), userId);
    }

    private int transition(long id, SeekPostStatus from, SeekPostStatus to) {
        LambdaUpdateWrapper<SeekPost> uw = new LambdaUpdateWrapper<SeekPost>()
                .eq(SeekPost::getId, id)
                .eq(SeekPost::getStatus, from)
                .set(SeekPost::getStatus, to)
                .set(SeekPost::getUpdatedAt, LocalDateTime.now());
        uw.setSql("version = version + 1");
        return seekPostMapper.update(null, uw);
    }

    private List<String> normalizeSlots(List<String> slots) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String slot : slots) {
            if (!StringUtils.hasText(slot)) {
                continue;
            }
            String s = slot.trim();
            if (!MatchService.isValidSlot(s)) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "时间片格式不正确: " + s);
            }
            result.add(s);
        }
        return List.copyOf(result);
    }

    private List<String> normalizeSkills(List<String> skills) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String skill : skills) {
            if (StringUtils.hasText(skill)) {
                result.add(skill.trim());
            }
        }
        return List.copyOf(result);
    }

    private SeekPostStatus parseStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return SeekPostStatus.ACTIVE;
        }
        try {
            return SeekPostStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "status 参数不正确");
        }
    }

    private PostSummaryDTO toSummary(SeekPost post, PublicUserDTO author, List<String> skills,
                                     List<String> slots, Integer matchScore) {
        return new PostSummaryDTO(post.getId(), "SEEK", post.getTitle(), null, post.getTargetCourseId(),
                assembler.course(post.getTargetCourseId()), author, skills, slots, null, 0, 0, null,
                post.getExpiresAt(), post.getStatus().name(), matchScore, null, null, post.getCreatedAt());
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
