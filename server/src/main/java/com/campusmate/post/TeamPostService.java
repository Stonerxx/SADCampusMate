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
import com.campusmate.post.dto.CourseBriefDTO;
import com.campusmate.post.dto.CreateTeamPostRequest;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.MemberDTO;
import com.campusmate.post.dto.PatchTeamPostRequest;
import com.campusmate.post.dto.PostSummaryDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.dto.RepublishTeamPostRequest;
import com.campusmate.post.dto.TeamListQuery;
import com.campusmate.post.dto.TeamPostDetailDTO;
import com.campusmate.post.entity.PostSkill;
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.TeamPostStatus;
import com.campusmate.post.mapper.PostSkillMapper;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.recruit.ContactService;
import com.campusmate.recruit.entity.Application;
import com.campusmate.recruit.entity.Invitation;
import com.campusmate.recruit.entity.Membership;
import com.campusmate.recruit.enums.ApplicationStatus;
import com.campusmate.recruit.enums.InvitationStatus;
import com.campusmate.recruit.enums.MembershipRole;
import com.campusmate.recruit.enums.MembershipStatus;
import com.campusmate.recruit.mapper.ApplicationMapper;
import com.campusmate.recruit.mapper.InvitationMapper;
import com.campusmate.recruit.mapper.MembershipMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSkill;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSkillMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 团队招募帖（UC-05/07/08/09/10/13/14）：
 * - 状态机与并发控制见 02-state-machines.md §2；写操作用「条件更新/行锁」保证幂等；
 * - 帖子行锁（FOR UPDATE）串行化名额事务（BR-23/24）；
 * - 内容安全检查在事务外做（02 §8.1，mock 实现无网络调用）。
 */
@Service
public class TeamPostService {

    private static final Logger log = LoggerFactory.getLogger(TeamPostService.class);

    /** 有效期档位（03 §3.2，BR 约定 7/15/30 天） */
    private static final Set<Integer> VALIDITY_DAYS = Set.of(7, 15, 30);
    /** BR-8（D8 已定）：同一用户同一课程最多 3 个进行中招募帖 */
    private static final int MAX_ACTIVE_POSTS_PER_COURSE = 3;

    private final TeamPostMapper teamPostMapper;
    private final SeekPostMapper seekPostMapper;
    private final PostSkillMapper postSkillMapper;
    private final MembershipMapper membershipMapper;
    private final ApplicationMapper applicationMapper;
    private final InvitationMapper invitationMapper;
    private final CourseMapper courseMapper;
    private final UserMapper userMapper;
    private final UserSkillMapper userSkillMapper;
    private final PostAssembler assembler;
    private final MatchService matchService;
    private final MessageService messageService;
    private final ContactService contactService;
    private final ContentSafetyService contentSafety;
    private final JsonUtil json;

    public TeamPostService(TeamPostMapper teamPostMapper, SeekPostMapper seekPostMapper,
                           PostSkillMapper postSkillMapper, MembershipMapper membershipMapper,
                           ApplicationMapper applicationMapper, InvitationMapper invitationMapper,
                           CourseMapper courseMapper, UserMapper userMapper, UserSkillMapper userSkillMapper,
                           PostAssembler assembler, MatchService matchService, MessageService messageService,
                           ContactService contactService, ContentSafetyService contentSafety, JsonUtil json) {
        this.teamPostMapper = teamPostMapper;
        this.seekPostMapper = seekPostMapper;
        this.postSkillMapper = postSkillMapper;
        this.membershipMapper = membershipMapper;
        this.applicationMapper = applicationMapper;
        this.invitationMapper = invitationMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.userSkillMapper = userSkillMapper;
        this.assembler = assembler;
        this.matchService = matchService;
        this.messageService = messageService;
        this.contactService = contactService;
        this.contentSafety = contentSafety;
        this.json = json;
    }

    // ============================== 发布 ==============================

    @Transactional
    public PostSummaryDTO create(long userId, CreateTeamPostRequest req) {
        contentSafety.check(req.title(), "title");
        contentSafety.check(req.description(), "description");
        contentSafety.check(req.roleRequirements(), "roleRequirements");
        assembler.requireActiveCourse(req.courseId());

        if (!VALIDITY_DAYS.contains(req.validityDays())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "有效期只能是 7/15/30 天");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(req.validityDays());
        if (req.deadline().isAfter(expiresAt)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "截止时间不能晚于有效期（BR-5）");
        }
        if (!req.deadline().isAfter(now)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "截止时间必须晚于当前时间");
        }
        List<String> slots = normalizeSlots(req.timeSlots());

        // BR-8：同一用户对同一课程最多 3 个 RECRUITING/PAUSED 帖
        long activeCount = teamPostMapper.selectCount(new LambdaQueryWrapper<TeamPost>()
                .eq(TeamPost::getAuthorId, userId)
                .eq(TeamPost::getCourseId, req.courseId())
                .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED));
        if (activeCount >= MAX_ACTIVE_POSTS_PER_COURSE) {
            throw new BizException(ErrorCode.CONFLICT, "同一课程最多同时发布 " + MAX_ACTIVE_POSTS_PER_COURSE + " 个招募帖");
        }

        TeamPost post = new TeamPost();
        post.setAuthorId(userId);
        post.setCourseId(req.courseId());
        post.setTitle(req.title().trim());
        post.setDescription(req.description().trim());
        post.setCapacity(req.capacity());
        post.setMemberCount(1); // 含发起者（D4）
        post.setRoleRequirements(trimToNull(req.roleRequirements()));
        post.setTimeSlots(slots.isEmpty() ? null : json.write(slots));
        post.setLocation(trimToNull(req.location()));
        post.setDeadline(req.deadline());
        post.setExpiresAt(expiresAt);
        post.setStatus(TeamPostStatus.RECRUITING);
        post.setVersion(0);
        teamPostMapper.insert(post);

        savePostSkills(post.getId(), req.skills());

        Membership initiator = new Membership();
        initiator.setTeamPostId(post.getId());
        initiator.setUserId(userId);
        initiator.setRole(MembershipRole.INITIATOR);
        initiator.setStatus(MembershipStatus.ACTIVE);
        initiator.setJoinedAt(now);
        membershipMapper.insert(initiator);

        log.info("发布招募帖 id={} author={} course={}", post.getId(), userId, req.courseId());
        return toSummary(post, assembler.user(userId), assembler.postSkills(PostType.TEAM, post.getId()), slots, null);
    }

    // ============================== 列表 ==============================

    public PageResult<PostSummaryDTO> list(TeamListQuery q, Long viewerId) {
        TeamPostStatus status = parseStatus(q.status());
        LambdaQueryWrapper<TeamPost> qw = new LambdaQueryWrapper<TeamPost>()
                .eq(TeamPost::getStatus, status)
                .eq(q.courseId() != null, TeamPost::getCourseId, q.courseId())
                .le(q.deadlineBefore() != null, TeamPost::getDeadline, q.deadlineBefore());

        // 作者年级/专业过滤：先查用户表拿作者 id 集
        if (StringUtils.hasText(q.grade()) || StringUtils.hasText(q.major())) {
            List<Long> authorIds = userMapper.selectList(new LambdaQueryWrapper<User>()
                            .eq(StringUtils.hasText(q.grade()), User::getGrade, trimToNull(q.grade()))
                            .eq(StringUtils.hasText(q.major()), User::getMajor, trimToNull(q.major())))
                    .stream().map(User::getId).toList();
            if (authorIds.isEmpty()) {
                return PageResult.of(new Page<TeamPost>(q.page(), q.size()), List.of());
            }
            qw.in(TeamPost::getAuthorId, authorIds);
        }

        // 技能标签过滤：先查 post_skill 拿帖子 id 集
        if (StringUtils.hasText(q.skill())) {
            List<Long> postIds = postSkillMapper.selectList(new LambdaQueryWrapper<PostSkill>()
                            .eq(PostSkill::getPostType, PostType.TEAM)
                            .eq(PostSkill::getSkillName, q.skill().trim()))
                    .stream().map(PostSkill::getPostId).toList();
            if (postIds.isEmpty()) {
                return PageResult.of(new Page<TeamPost>(q.page(), q.size()), List.of());
            }
            qw.in(TeamPost::getId, postIds);
        }

        if (Boolean.TRUE.equals(q.hasSlots())) {
            qw.isNotNull(TeamPost::getTimeSlots).ne(TeamPost::getTimeSlots, "[]");
        }

        // keyword：标题/角色要求/课程名/技能（不搜 description，契约 §2.3 注）
        if (StringUtils.hasText(q.q())) {
            String keyword = q.q().trim();
            List<Long> courseIds = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                            .like(Course::getName, keyword)).stream().map(Course::getId).toList();
            qw.and(w -> w.like(TeamPost::getTitle, keyword)
                    .or().like(TeamPost::getRoleRequirements, keyword)
                    .or(!courseIds.isEmpty(), w2 -> w2.in(TeamPost::getCourseId, courseIds)));
        }

        if ("deadlineAsc".equals(q.sort())) {
            qw.orderByAsc(TeamPost::getDeadline);
        } else {
            qw.orderByDesc(TeamPost::getCreatedAt).orderByDesc(TeamPost::getId);
        }

        Page<TeamPost> page = teamPostMapper.selectPage(new Page<>(q.page(), q.size()), qw);
        return PageResult.of(page, toSummaries(page.getRecords(), loadProfile(viewerId), null));
    }

    // ============================== 详情 ==============================

    public TeamPostDetailDTO detail(long id, Long viewerId, Long seekPostId) {
        TeamPost post = requirePost(id);
        PublicUserDTO author = assembler.user(post.getAuthorId());
        List<String> skills = assembler.postSkills(PostType.TEAM, id);
        List<String> slots = json.readStringList(post.getTimeSlots());

        boolean isAuthor = viewerId != null && viewerId.equals(post.getAuthorId());
        boolean isMember = viewerId != null && isActiveMember(id, viewerId);
        boolean applied = viewerId != null && !isAuthor && !isMember && hasPendingApplication(id, viewerId);

        MatchDTO match = null;
        if (viewerId != null) {
            match = matchFor(viewerId, post, skills, slots, seekPostId);
        }

        String contactStatus = isMember ? contactService.contactStatus(id) : "LOCKED";
        boolean canApply = !isAuthor && !isMember && !applied
                && post.getStatus() == TeamPostStatus.RECRUITING
                && post.getMemberCount() < post.getCapacity()
                && post.getDeadline().isAfter(LocalDateTime.now());

        return new TeamPostDetailDTO(post.getId(), "TEAM", post.getTitle(), post.getCourseId(),
                assembler.course(post.getCourseId()), author, skills, slots, post.getLocation(),
                post.getMemberCount(), post.getCapacity(), post.getDeadline(), post.getExpiresAt(),
                post.getStatus().name(), post.getCreatedAt(), post.getDescription(), post.getRoleRequirements(),
                match, contactStatus, isAuthor, applied, isMember, canApply);
    }

    // ============================== 状态机动作（作者） ==============================

    @Transactional
    public TeamPostDetailDTO patchExpires(long userId, long id, PatchTeamPostRequest req) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        if (!req.expiresAt().isAfter(post.getExpiresAt())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "只能延长有效期");
        }
        int rows = teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED)
                .set(TeamPost::getExpiresAt, req.expiresAt())
                .set(TeamPost::getVersion, post.getVersion() + 1)
                .set(TeamPost::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前状态不允许调整有效期");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public TeamPostDetailDTO pause(long userId, long id) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        if (transition(id, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED, null) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有招募中的帖子可以暂停");
        }
        return detail(id, userId, null);
    }

    @Transactional
    public TeamPostDetailDTO resume(long userId, long id) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        if (!post.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "帖子已到期，请重新发布");
        }
        if (transition(id, TeamPostStatus.PAUSED, TeamPostStatus.RECRUITING, null) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有暂停中的帖子可以恢复");
        }
        return detail(id, userId, null);
    }

    /**
     * 关闭招募（保留团队，D6）：待处理申请/邀请失效，ACTIVE 成员保留。
     */
    @Transactional
    public TeamPostDetailDTO close(long userId, long id) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        int rows = teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED)
                .set(TeamPost::getStatus, TeamPostStatus.CLOSED)
                .set(TeamPost::getClosedAt, LocalDateTime.now())
                .set(TeamPost::getVersion, post.getVersion() + 1)
                .set(TeamPost::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前状态不允许关闭");
        }
        invalidateAllPending(id, "POST_CLOSED");
        return detail(id, userId, null);
    }

    /**
     * 结束组队/解散（D6）：全员 membership 结束，member_count=0，联系方式收回。
     * 允许从任何「团队仍在」的状态发起（RECRUITING/PAUSED/FILLED/CLOSED/EXPIRED）。
     */
    @Transactional
    public TeamPostDetailDTO end(long userId, long id) {
        TeamPost post = teamPostMapper.selectByIdForUpdate(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);
        if (post.getMemberCount() <= 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "团队已解散");
        }
        LocalDateTime now = LocalDateTime.now();
        teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .set(TeamPost::getStatus, TeamPostStatus.CLOSED)
                .set(TeamPost::getMemberCount, 0)
                .set(TeamPost::getClosedAt, now)
                .set(TeamPost::getVersion, post.getVersion() + 1)
                .set(TeamPost::getUpdatedAt, now));

        List<Membership> members = membershipMapper.selectList(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, id)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE));
        membershipMapper.update(null, new LambdaUpdateWrapper<Membership>()
                .eq(Membership::getTeamPostId, id)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)
                .set(Membership::getStatus, MembershipStatus.ENDED)
                .set(Membership::getEndedAt, now)
                .set(Membership::getEndedBy, userId)
                .set(Membership::getEndReason, "TEAM_ENDED")
                .set(Membership::getUpdatedAt, now));
        // 失效残留待处理项，避免「解散后又被通过」
        invalidateAllPending(id, "POST_CLOSED");

        String title = post.getTitle();
        for (Membership m : members) {
            if (!m.getUserId().equals(userId)) {
                messageService.create(m.getUserId(), MessageType.MEMBERSHIP_ENDED,
                        "团队已解散", "《" + title + "》的发起者结束了组队",
                        Map.of("teamPostId", id));
            }
        }
        return detail(id, userId, null);
    }

    /** 重新打开（团队仍在，member_count>0） */
    @Transactional
    public TeamPostDetailDTO reopen(long userId, long id) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        if (post.getMemberCount() <= 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "团队已解散，无法重新打开，请新建帖子");
        }
        if (!post.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "帖子已到期，请重新发布");
        }
        if (transition(id, TeamPostStatus.CLOSED, TeamPostStatus.RECRUITING, null) == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有已关闭的帖子可以重新打开");
        }
        return detail(id, userId, null);
    }

    /** 重新发布（EXPIRED → RECRUITING，保留团队，重设截止/有效期） */
    @Transactional
    public TeamPostDetailDTO republish(long userId, long id, RepublishTeamPostRequest req) {
        TeamPost post = requirePost(id);
        requireAuthor(post, userId);
        if (post.getMemberCount() <= 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "团队已解散，无法重新发布，请新建帖子");
        }
        if (!VALIDITY_DAYS.contains(req.validityDays())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "有效期只能是 7/15/30 天");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(req.validityDays());
        if (req.deadline().isAfter(expiresAt)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "截止时间不能晚于有效期（BR-5）");
        }
        if (!req.deadline().isAfter(now)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "截止时间必须晚于当前时间");
        }
        int rows = teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .eq(TeamPost::getStatus, TeamPostStatus.EXPIRED)
                .set(TeamPost::getStatus, TeamPostStatus.RECRUITING)
                .set(TeamPost::getDeadline, req.deadline())
                .set(TeamPost::getExpiresAt, expiresAt)
                .set(TeamPost::getClosedAt, null)
                .set(TeamPost::getVersion, post.getVersion() + 1)
                .set(TeamPost::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只有已过期的帖子可以重新发布");
        }
        return detail(id, userId, null);
    }

    /**
     * 成员退出（BR-25/D6）：普通成员结束自己的 membership，释放名额；
     * 发起者退出视为解散（02 §6.1）。
     */
    @Transactional
    public TeamPostDetailDTO leave(long userId, long id) {
        TeamPost post = teamPostMapper.selectByIdForUpdate(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        Membership mine = membershipMapper.selectOne(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, id)
                .eq(Membership::getUserId, userId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE));
        if (mine == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "你不在该团队中");
        }
        if (mine.getRole() == MembershipRole.INITIATOR) {
            return end(userId, id);
        }
        LocalDateTime now = LocalDateTime.now();
        membershipMapper.update(null, new LambdaUpdateWrapper<Membership>()
                .eq(Membership::getId, mine.getId())
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)
                .set(Membership::getStatus, MembershipStatus.ENDED)
                .set(Membership::getEndedAt, now)
                .set(Membership::getEndedBy, userId)
                .set(Membership::getEndReason, "LEFT")
                .set(Membership::getUpdatedAt, now));
        boolean wasFilled = post.getStatus() == TeamPostStatus.FILLED;
        teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .set(TeamPost::getMemberCount, post.getMemberCount() - 1)
                .set(TeamPost::getStatus, wasFilled ? TeamPostStatus.RECRUITING : post.getStatus())
                .set(TeamPost::getVersion, post.getVersion() + 1)
                .set(TeamPost::getUpdatedAt, now));
        messageService.create(post.getAuthorId(), MessageType.MEMBERSHIP_ENDED,
                "成员退出", "有成员退出了《" + post.getTitle() + "》",
                Map.of("teamPostId", id));
        return detail(id, userId, null);
    }

    // ============================== 成员 ==============================

    public List<MemberDTO> members(long id) {
        requirePost(id);
        List<Membership> memberships = membershipMapper.selectList(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, id)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)
                .orderByAsc(Membership::getJoinedAt));
        Map<Long, PublicUserDTO> users = assembler.users(
                memberships.stream().map(Membership::getUserId).toList());
        List<MemberDTO> result = new ArrayList<>();
        for (Membership m : memberships) {
            PublicUserDTO u = users.get(m.getUserId());
            if (u == null) {
                continue;
            }
            result.add(new MemberDTO(u.id(), u.nickname(), u.avatarUrl(), u.grade(), u.major(),
                    u.skills(), m.getRole().name(), m.getJoinedAt()));
        }
        return result;
    }

    /** /me/posts：我的招募帖 + 求组帖合并列表（简化为内存合并分页，课程项目规模足够） */
    public PageResult<PostSummaryDTO> myPosts(long userId, long pageNo, long size) {
        List<TeamPost> teamPosts = teamPostMapper.selectList(new LambdaQueryWrapper<TeamPost>()
                .eq(TeamPost::getAuthorId, userId)
                .orderByDesc(TeamPost::getCreatedAt)
                .last("LIMIT 200"));
        List<SeekPost> seekPosts = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .eq(SeekPost::getAuthorId, userId)
                .orderByDesc(SeekPost::getCreatedAt)
                .last("LIMIT 200"));
        List<PostSummaryDTO> all = new ArrayList<>(toSummaries(teamPosts, loadProfile(userId), null));
        all.addAll(toSeekSummaries(seekPosts, null));
        all.sort(Comparator.comparing(PostSummaryDTO::createdAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(PostSummaryDTO::id, Comparator.reverseOrder()));
        long total = all.size();
        int from = (int) ((pageNo - 1) * size);
        List<PostSummaryDTO> items = from >= total ? List.of()
                : all.subList(from, (int) Math.min(total, from + size));
        return new PageResult<>(items, pageNo, size, total, from + size < total);
    }

    // ============================== 匹配（供 AI 推荐理由复用） ==============================

    /**
     * 登录用户对招募帖的匹配（03 §8.4）：带 seekPostId 按求组帖算，不带按个人资料简化匹配。
     * 供 /ai/match-reason 与详情页同口径取 facts，保证「事实确定性、LLM 只转写」（AI-ACC-1）。
     */
    public MatchDTO viewerMatch(long viewerId, long teamPostId, Long seekPostId) {
        TeamPost post = requirePost(teamPostId);
        List<String> skills = assembler.postSkills(PostType.TEAM, teamPostId);
        List<String> slots = json.readStringList(post.getTimeSlots());
        return matchFor(viewerId, post, skills, slots, seekPostId);
    }

    // ============================== 定时任务（内部，X-JOB-TOKEN） ==============================

    /**
     * 过期流转（幂等，03 §2.6 /internal/jobs/expire-posts）：
     * RECRUITING/PAUSED 且已过有效期 → EXPIRED；失效待处理申请/邀请并通知（BR-23）。
     */
    @Transactional
    public int expireOverdue(LocalDateTime now) {
        List<TeamPost> overdue = teamPostMapper.selectList(new LambdaQueryWrapper<TeamPost>()
                .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED)
                .lt(TeamPost::getExpiresAt, now));
        int count = 0;
        for (TeamPost post : overdue) {
            int rows = teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                    .eq(TeamPost::getId, post.getId())
                    .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED)
                    .set(TeamPost::getStatus, TeamPostStatus.EXPIRED)
                    .set(TeamPost::getUpdatedAt, now));
            if (rows == 0) {
                continue; // 并发已处理，幂等
            }
            invalidateAllPending(post.getId(), "POST_EXPIRED");
            messageService.create(post.getAuthorId(), MessageType.POST_EXPIRED,
                    "招募帖已过期", "《" + post.getTitle() + "》已过有效期，已自动过期，可重新发布保留团队",
                    Map.of("teamPostId", post.getId()));
            count++;
        }
        if (count > 0) {
            log.info("过期招募帖流转 {} 条", count);
        }
        return count;
    }

    /** 到期提醒（幂等）：24 小时内到期且未提醒 → POST_EXPIRING 消息 + 打标（expiry_reminded_at）。 */
    @Transactional
    public int remindExpiring(LocalDateTime now) {
        List<TeamPost> expiring = teamPostMapper.selectList(new LambdaQueryWrapper<TeamPost>()
                .in(TeamPost::getStatus, TeamPostStatus.RECRUITING, TeamPostStatus.PAUSED)
                .isNull(TeamPost::getExpiryRemindedAt)
                .gt(TeamPost::getExpiresAt, now)
                .le(TeamPost::getExpiresAt, now.plusDays(1)));
        int count = 0;
        for (TeamPost post : expiring) {
            int rows = teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                    .eq(TeamPost::getId, post.getId())
                    .isNull(TeamPost::getExpiryRemindedAt)
                    .set(TeamPost::getExpiryRemindedAt, now));
            if (rows == 0) {
                continue;
            }
            messageService.create(post.getAuthorId(), MessageType.POST_EXPIRING,
                    "招募帖即将过期", "《" + post.getTitle() + "》将于 24 小时内过期，如仍需招募请提前续期",
                    Map.of("teamPostId", post.getId()));
            count++;
        }
        return count;
    }

    // ============================== 内部工具 ==============================

    TeamPost requirePost(long id) {
        TeamPost post = teamPostMapper.selectById(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        return post;
    }

    void requireAuthor(TeamPost post, long userId) {
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以执行此操作");
        }
    }

    boolean isActiveMember(long teamPostId, long userId) {
        return membershipMapper.selectCount(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, teamPostId)
                .eq(Membership::getUserId, userId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)) > 0;
    }

    boolean hasPendingApplication(long teamPostId, long userId) {
        return applicationMapper.selectCount(new LambdaQueryWrapper<Application>()
                .eq(Application::getTeamPostId, teamPostId)
                .eq(Application::getApplicantId, userId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)) > 0;
    }

    boolean hasPendingInvitation(long teamPostId, long userId) {
        return invitationMapper.selectCount(new LambdaQueryWrapper<Invitation>()
                .eq(Invitation::getTeamPostId, teamPostId)
                .eq(Invitation::getInviteeId, userId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING)) > 0;
    }

    /** 失效该帖全部待处理申请与邀请（关闭/满员/解散），并逐人通知（BR-23） */
    void invalidateAllPending(long teamPostId, String reason) {
        LocalDateTime now = LocalDateTime.now();
        List<Application> apps = applicationMapper.selectList(new LambdaQueryWrapper<Application>()
                .eq(Application::getTeamPostId, teamPostId)
                .eq(Application::getStatus, ApplicationStatus.PENDING));
        if (!apps.isEmpty()) {
            applicationMapper.update(null, new LambdaUpdateWrapper<Application>()
                    .eq(Application::getTeamPostId, teamPostId)
                    .eq(Application::getStatus, ApplicationStatus.PENDING)
                    .set(Application::getStatus, ApplicationStatus.INVALIDATED)
                    .set(Application::getInvalidReason, reason)
                    .set(Application::getUpdatedAt, now));
        }
        List<Invitation> invs = invitationMapper.selectList(new LambdaQueryWrapper<Invitation>()
                .eq(Invitation::getTeamPostId, teamPostId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING));
        if (!invs.isEmpty()) {
            invitationMapper.update(null, new LambdaUpdateWrapper<Invitation>()
                    .eq(Invitation::getTeamPostId, teamPostId)
                    .eq(Invitation::getStatus, InvitationStatus.PENDING)
                    .set(Invitation::getStatus, InvitationStatus.INVALIDATED)
                    .set(Invitation::getInvalidReason, reason)
                    .set(Invitation::getUpdatedAt, now));
        }
        TeamPost post = teamPostMapper.selectById(teamPostId);
        String title = post == null ? "" : post.getTitle();
        for (Application a : apps) {
            messageService.create(a.getApplicantId(), MessageType.APPLICATION_INVALIDATED,
                    "申请已失效", "你在《" + title + "》的加入申请已失效（" + reasonText(reason) + "）",
                    Map.of("teamPostId", teamPostId, "applicationId", a.getId()));
        }
        for (Invitation i : invs) {
            messageService.create(i.getInviteeId(), MessageType.INVITATION_INVALIDATED,
                    "邀请已失效", "《" + title + "》对你的邀请已失效（" + reasonText(reason) + "）",
                    Map.of("teamPostId", teamPostId, "invitationId", i.getId()));
        }
    }

    private static String reasonText(String reason) {
        return switch (reason) {
            case "POST_FULL" -> "名额已满";
            case "POST_CLOSED" -> "招募已关闭";
            case "POST_EXPIRED" -> "帖子已过期";
            default -> "帖子状态变化";
        };
    }

    private int transition(long id, TeamPostStatus from, TeamPostStatus to, LocalDateTime closedAt) {
        LambdaUpdateWrapper<TeamPost> uw = new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, id)
                .eq(TeamPost::getStatus, from)
                .set(TeamPost::getStatus, to)
                .set(TeamPost::getUpdatedAt, LocalDateTime.now());
        uw.setSql("version = version + 1");
        if (closedAt != null) {
            uw.set(TeamPost::getClosedAt, closedAt);
        }
        return teamPostMapper.update(null, uw);
    }

    /** 匹配用的个人资料快照（避免列表逐帖查库） */
    private record Profile(String grade, String major, List<String> skills) {
    }

    private Profile loadProfile(Long userId) {
        if (userId == null) {
            return null;
        }
        User viewer = userMapper.selectById(userId);
        if (viewer == null) {
            return new Profile(null, null, List.of());
        }
        List<String> skills = userSkillMapper.selectList(new LambdaQueryWrapper<UserSkill>()
                        .eq(UserSkill::getUserId, userId))
                .stream().map(UserSkill::getSkillName).toList();
        return new Profile(viewer.getGrade(), viewer.getMajor(), skills);
    }

    /** 招募帖的匹配输入；course 目标年级/专业由调用方批量传入。 */
    private MatchService.TeamInput teamInput(TeamPost post, List<String> skills, List<String> slots,
                                             Course course) {
        return new MatchService.TeamInput(post.getCourseId(),
                course == null ? null : course.getTargetGrade(),
                course == null ? null : course.getTargetMajor(),
                skills, post.getRoleRequirements(), slots, post.getCreatedAt(), post.getExpiresAt());
    }

    private MatchDTO matchFor(long viewerId, TeamPost post, List<String> skills, List<String> slots,
                              Long seekPostId) {
        Course course = courseMapper.selectById(post.getCourseId());
        MatchService.TeamInput team = teamInput(post, skills, slots, course);
        if (seekPostId != null) {
            SeekPost seek = seekPostMapper.selectById(seekPostId);
            if (seek == null || !seek.getAuthorId().equals(viewerId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "只能使用自己的求组帖计算匹配");
            }
            Profile profile = loadProfile(viewerId);
            MatchService.SeekInput seekInput = new MatchService.SeekInput(seek.getTargetCourseId(),
                    assembler.postSkills(PostType.SEEK, seek.getId()), seek.getExpectedRole(),
                    json.readStringList(seek.getTimeSlots()),
                    profile == null ? null : profile.grade(), profile == null ? null : profile.major(),
                    seek.getCreatedAt(), seek.getExpiresAt());
            return matchService.match(team, seekInput, LocalDateTime.now(), false);
        }
        // 个人资料视角简化匹配（03 §8.4）
        Profile profile = loadProfile(viewerId);
        return matchService.matchProfile(team,
                profile == null ? List.of() : profile.skills(),
                profile == null ? null : profile.grade(), profile == null ? null : profile.major(),
                LocalDateTime.now());
    }

    /** 列表批量匹配：profile 与课程信息已预加载。 */
    private MatchDTO matchWith(TeamPost post, List<String> skills, List<String> slots,
                               Profile profile, Map<Long, Course> courses) {
        MatchService.TeamInput team = teamInput(post, skills, slots, courses.get(post.getCourseId()));
        return matchService.matchProfile(team,
                profile == null ? List.of() : profile.skills(),
                profile == null ? null : profile.grade(), profile == null ? null : profile.major(),
                LocalDateTime.now());
    }

    private void savePostSkills(long postId, List<String> skills) {
        if (skills == null) {
            return;
        }
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        for (String skill : skills) {
            if (StringUtils.hasText(skill)) {
                deduped.add(skill.trim());
            }
        }
        for (String skill : deduped) {
            PostSkill ps = new PostSkill();
            ps.setPostType(PostType.TEAM);
            ps.setPostId(postId);
            ps.setSkillName(skill);
            postSkillMapper.insert(ps);
        }
    }

    List<String> normalizeSlots(List<String> slots) {
        if (slots == null) {
            return List.of();
        }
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

    private TeamPostStatus parseStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return TeamPostStatus.RECRUITING; // 默认只看招募中（与前端 Mock 一致）
        }
        try {
            return TeamPostStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "status 参数不正确");
        }
    }

    private List<PostSummaryDTO> toSummaries(List<TeamPost> posts, Profile profile, Long seekPostId) {
        if (posts.isEmpty()) {
            return List.of();
        }
        List<Long> ids = posts.stream().map(TeamPost::getId).toList();
        List<Long> courseIds = posts.stream().map(TeamPost::getCourseId).distinct().toList();
        List<Long> authorIds = posts.stream().map(TeamPost::getAuthorId).distinct().toList();
        Map<Long, List<String>> skillsMap = assembler.postSkills(PostType.TEAM, ids);
        Map<Long, PublicUserDTO> authors = assembler.users(authorIds);
        Map<Long, CourseBriefDTO> courses = assembler.courses(courseIds);
        Map<Long, Course> courseRows = courseMapper.selectBatchIds(courseIds).stream()
                .collect(java.util.stream.Collectors.toMap(Course::getId, c -> c));

        List<PostSummaryDTO> result = new ArrayList<>();
        for (TeamPost p : posts) {
            List<String> slots = json.readStringList(p.getTimeSlots());
            List<String> skills = skillsMap.getOrDefault(p.getId(), List.of());
            Integer matchScore = null;
            if (profile != null && seekPostId == null) {
                matchScore = matchWith(p, skills, slots, profile, courseRows).score();
            }
            result.add(new PostSummaryDTO(p.getId(), "TEAM", p.getTitle(), p.getCourseId(), null,
                    courses.get(p.getCourseId()), authors.get(p.getAuthorId()), skills, slots,
                    p.getLocation(), p.getMemberCount(), p.getCapacity(), p.getDeadline(),
                    p.getExpiresAt(), p.getStatus().name(), matchScore, p.getCreatedAt()));
        }
        return result;
    }

    List<PostSummaryDTO> toSeekSummaries(List<SeekPost> posts, MatchDTO match) {
        if (posts.isEmpty()) {
            return List.of();
        }
        List<Long> ids = posts.stream().map(SeekPost::getId).toList();
        Map<Long, List<String>> skillsMap = assembler.postSkills(PostType.SEEK, ids);
        Map<Long, PublicUserDTO> authors = assembler.users(
                posts.stream().map(SeekPost::getAuthorId).distinct().toList());
        List<PostSummaryDTO> result = new ArrayList<>();
        for (SeekPost p : posts) {
            result.add(new PostSummaryDTO(p.getId(), "SEEK", p.getTitle(), null, p.getTargetCourseId(),
                    assembler.course(p.getTargetCourseId()), authors.get(p.getAuthorId()),
                    skillsMap.getOrDefault(p.getId(), List.of()), json.readStringList(p.getTimeSlots()),
                    null, 0, 0, null, p.getExpiresAt(), p.getStatus().name(),
                    match == null ? null : match.score(), p.getCreatedAt()));
        }
        return result;
    }

    private PostSummaryDTO toSummary(TeamPost post, PublicUserDTO author, List<String> skills,
                                     List<String> slots, Integer matchScore) {
        return new PostSummaryDTO(post.getId(), "TEAM", post.getTitle(), post.getCourseId(), null,
                assembler.course(post.getCourseId()), author, skills, slots, post.getLocation(),
                post.getMemberCount(), post.getCapacity(), post.getDeadline(), post.getExpiresAt(),
                post.getStatus().name(), matchScore, post.getCreatedAt());
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
