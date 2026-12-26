package com.campusmate.recruit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.message.MessageService;
import com.campusmate.message.enums.MessageType;
import com.campusmate.post.MatchService;
import com.campusmate.post.PostAssembler;
import com.campusmate.post.StudentMatchService;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.TeamPostStatus;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.recruit.dto.ApplicationDTO;
import com.campusmate.recruit.dto.ApproveResultDTO;
import com.campusmate.recruit.dto.CreateApplicationRequest;
import com.campusmate.recruit.dto.MyApplicationDTO;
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
import com.campusmate.user.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 加入申请（UC-09/10，02-state-machines.md §4）：
 * - 申请/通过都先锁帖子行（FOR UPDATE），串行化名额与 BR-23/24 校验；
 * - 状态更新用「UPDATE ... WHERE status='PENDING'」，重复点击只有一次生效（§8）；
 * - 唯一索引 uk_app_pending 兜底 BR-12。
 */
@Service
public class ApplicationService {

    private final ApplicationMapper applicationMapper;
    private final InvitationMapper invitationMapper;
    private final MembershipMapper membershipMapper;
    private final TeamPostMapper teamPostMapper;
    private final UserMapper userMapper;
    private final CourseMapper courseMapper;
    private final PostAssembler assembler;
    private final StudentMatchService studentMatchService;
    private final MessageService messageService;
    private final ContentSafetyService contentSafety;
    private final JsonUtil json;

    public ApplicationService(ApplicationMapper applicationMapper, InvitationMapper invitationMapper,
                              MembershipMapper membershipMapper, TeamPostMapper teamPostMapper,
                              UserMapper userMapper, CourseMapper courseMapper, PostAssembler assembler,
                              StudentMatchService studentMatchService, MessageService messageService,
                              ContentSafetyService contentSafety, JsonUtil json) {
        this.applicationMapper = applicationMapper;
        this.invitationMapper = invitationMapper;
        this.membershipMapper = membershipMapper;
        this.teamPostMapper = teamPostMapper;
        this.userMapper = userMapper;
        this.courseMapper = courseMapper;
        this.assembler = assembler;
        this.studentMatchService = studentMatchService;
        this.messageService = messageService;
        this.contentSafety = contentSafety;
        this.json = json;
    }

    // ============================== 提交申请 ==============================

    @Transactional
    public ApplicationDTO apply(long userId, long teamPostId, CreateApplicationRequest req) {
        contentSafety.check(req.reason(), "reason");
        TeamPost post = teamPostMapper.selectByIdForUpdate(teamPostId);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        checkCanJoin(post, userId, true);

        LocalDateTime now = LocalDateTime.now();
        Application app = new Application();
        app.setTeamPostId(teamPostId);
        app.setApplicantId(userId);
        app.setReason(req.reason().trim());
        app.setExpectedRole(req.expectedRole().trim());
        app.setStatus(ApplicationStatus.PENDING);
        applicationMapper.insert(app);

        User applicant = userMapper.selectById(userId);
        messageService.create(post.getAuthorId(), MessageType.APPLICATION_CREATED,
                "收到新的加入申请",
                (applicant == null ? "有人" : applicant.getNickname()) + " 申请加入《" + post.getTitle() + "》",
                Map.of("teamPostId", teamPostId, "applicationId", app.getId()));
        return toDTO(app, assembler.user(userId), null);
    }

    /** 申请/邀请共用的帖子守卫（03 §4 权限矩阵 + 02 §9 边界用例） */
    private void checkCanJoin(TeamPost post, long userId, boolean byApplication) {
        if (post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能申请/邀请自己的帖子");
        }
        if (post.getStatus() == TeamPostStatus.PAUSED) {
            throw new BizException(ErrorCode.POST_PAUSED);
        }
        if (post.getStatus() != TeamPostStatus.RECRUITING) {
            throw new BizException(ErrorCode.POST_NOT_RECRUITING);
        }
        if (!post.getDeadline().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.POST_DEADLINE_PASSED);
        }
        if (post.getMemberCount() >= post.getCapacity()) {
            throw new BizException(ErrorCode.POST_FULL);
        }
        if (isActiveMember(post.getId(), userId)) {
            throw new BizException(ErrorCode.ALREADY_MEMBER);
        }
        if (byApplication) {
            if (hasPendingApplication(post.getId(), userId)) {
                throw new BizException(ErrorCode.DUPLICATE_APPLICATION);
            }
            if (hasPendingInvitation(post.getId(), userId)) {
                throw new BizException(ErrorCode.PENDING_CONFLICT, "该帖已有对你的待处理邀请，请先处理");
            }
        } else {
            if (hasPendingInvitation(post.getId(), userId)) {
                throw new BizException(ErrorCode.DUPLICATE_INVITATION);
            }
            if (hasPendingApplication(post.getId(), userId)) {
                throw new BizException(ErrorCode.PENDING_CONFLICT, "该帖已有该学生的待处理申请，请先处理");
            }
        }
    }

    // ============================== 查询 ==============================

    /**
     * 作者视角：该帖的待处理/历史申请（不含联系方式）。
     * 申请人技能批量加载（PR #7 修复）；match 为 UC-10 匹配度，与首页/详情/推荐理由同口径（03 §8.4）。
     */
    public List<ApplicationDTO> listForPost(long userId, long teamPostId) {
        TeamPost post = teamPostMapper.selectById(teamPostId);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以查看申请列表");
        }
        List<Application> apps = applicationMapper.selectList(new LambdaQueryWrapper<Application>()
                .eq(Application::getTeamPostId, teamPostId)
                .orderByDesc(Application::getCreatedAt));
        if (apps.isEmpty()) {
            return List.of();
        }
        List<Long> ids = apps.stream().map(Application::getApplicantId).distinct().toList();
        Map<Long, PublicUserDTO> applicants = assembler.users(ids);
        MatchService.TeamInput team = teamInputFor(post);
        Map<Long, StudentMatchService.StudentProfile> profiles = studentMatchService.profiles(ids);
        Map<Long, SeekPost> seeks = studentMatchService.latestValidSeekByAuthor(ids,
                post.getCourseId(), LocalDateTime.now());
        List<ApplicationDTO> result = new ArrayList<>();
        for (Application app : apps) {
            MatchDTO match = studentMatchService.matchWith(
                    profiles.get(app.getApplicantId()), seeks.get(app.getApplicantId()), team,
                    LocalDateTime.now());
            result.add(toDTO(app, applicants.get(app.getApplicantId()), match));
        }
        return result;
    }

    /** 招募帖的匹配输入（UC-10 与详情页同口径） */
    private MatchService.TeamInput teamInputFor(TeamPost post) {
        return MatchService.teamInput(post,
                assembler.postSkills(PostType.TEAM, post.getId()),
                json.readStringList(post.getTimeSlots()),
                courseMapper.selectById(post.getCourseId()));
    }

    /** /me/applications：我发出的申请 */
    public PageResult<MyApplicationDTO> listMine(long userId, long pageNo, long size) {
        Page<Application> page = applicationMapper.selectPage(new Page<>(pageNo, size),
                new LambdaQueryWrapper<Application>()
                        .eq(Application::getApplicantId, userId)
                        .orderByDesc(Application::getCreatedAt));
        List<Long> postIds = page.getRecords().stream().map(Application::getTeamPostId).distinct().toList();
        Map<Long, String> titles = postIds.isEmpty() ? Map.of()
                : teamPostMapper.selectBatchIds(postIds).stream()
                        .collect(java.util.stream.Collectors.toMap(TeamPost::getId, TeamPost::getTitle));
        return PageResult.of(page, page.getRecords().stream()
                .map(a -> new MyApplicationDTO(a.getId(), a.getTeamPostId(),
                        titles.getOrDefault(a.getTeamPostId(), ""), a.getReason(), a.getExpectedRole(),
                        a.getStatus().name(), a.getCreatedAt()))
                .toList());
    }

    /** 申请人/作者/管理员可看（03 §2.5），UC-10 匹配度与列表同口径 */
    public ApplicationDTO detail(long userId, long applicationId, boolean admin) {
        Application app = requireApplication(applicationId);
        TeamPost post = teamPostMapper.selectById(app.getTeamPostId());
        if (!admin && !app.getApplicantId().equals(userId)
                && (post == null || !post.getAuthorId().equals(userId))) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看该申请");
        }
        MatchDTO match = post == null ? null : studentMatchService.match(
                app.getApplicantId(), post.getCourseId(), teamInputFor(post), null, LocalDateTime.now());
        return toDTO(app, assembler.user(app.getApplicantId()), match);
    }

    // ============================== 通过 / 拒绝 ==============================

    @Transactional
    public ApproveResultDTO approve(long userId, long applicationId) {
        Application app = requireApplication(applicationId);
        TeamPost post = teamPostMapper.selectByIdForUpdate(app.getTeamPostId());
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);
        checkApprovalGuards(post);

        LocalDateTime now = LocalDateTime.now();
        int rows = applicationMapper.update(null, new LambdaUpdateWrapper<Application>()
                .eq(Application::getId, applicationId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)
                .set(Application::getStatus, ApplicationStatus.APPROVED)
                .set(Application::getDecidedBy, userId)
                .set(Application::getDecidedAt, now)
                .set(Application::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "该申请已被处理");
        }

        // BR-24：失效该申请人同帖的待处理邀请
        invalidateInvitationsOf(app.getTeamPostId(), app.getApplicantId(), now);

        Membership membership = addMember(app.getTeamPostId(), app.getApplicantId(), now);
        boolean filled = post.getMemberCount() + 1 >= post.getCapacity();
        updatePostCount(post, now, filled);

        User applicant = userMapper.selectById(app.getApplicantId());
        messageService.create(app.getApplicantId(), MessageType.APPLICATION_APPROVED,
                "申请已通过", "你已成功加入《" + post.getTitle() + "》",
                Map.of("teamPostId", post.getId(), "applicationId", applicationId));
        if (filled) {
            invalidateAllPendingExcept(post.getId(), null, "POST_FULL", now);
        }
        return ApproveResultDTO.ofApplication(applicationId, membership.getId(),
                post.getId(), filled ? "FILLED" : "RECRUITING", post.getMemberCount() + 1);
    }

    @Transactional
    public void reject(long userId, long applicationId) {
        Application app = requireApplication(applicationId);
        TeamPost post = teamPostMapper.selectById(app.getTeamPostId());
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);
        if (post.getStatus() == TeamPostStatus.CLOSED || post.getStatus() == TeamPostStatus.EXPIRED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "帖子已关闭/过期，无法处理申请");
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = applicationMapper.update(null, new LambdaUpdateWrapper<Application>()
                .eq(Application::getId, applicationId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)
                .set(Application::getStatus, ApplicationStatus.REJECTED)
                .set(Application::getDecidedBy, userId)
                .set(Application::getDecidedAt, now)
                .set(Application::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "该申请已被处理");
        }
        messageService.create(app.getApplicantId(), MessageType.APPLICATION_REJECTED,
                "申请未通过", "你申请加入《" + post.getTitle() + "》未被通过",
                Map.of("teamPostId", post.getId(), "applicationId", applicationId));
    }

    // ============================== 内部工具（供邀请接受复用） ==============================

    void checkApprovalGuards(TeamPost post) {
        if (post.getStatus() == TeamPostStatus.PAUSED) {
            throw new BizException(ErrorCode.POST_PAUSED);
        }
        if (post.getStatus() != TeamPostStatus.RECRUITING) {
            throw new BizException(ErrorCode.POST_NOT_RECRUITING);
        }
        if (!post.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.POST_NOT_RECRUITING, "帖子已过期");
        }
        if (post.getMemberCount() >= post.getCapacity()) {
            throw new BizException(ErrorCode.POST_FULL);
        }
    }

    Membership addMember(long teamPostId, long memberId, LocalDateTime now) {
        Membership membership = new Membership();
        membership.setTeamPostId(teamPostId);
        membership.setUserId(memberId);
        membership.setRole(MembershipRole.MEMBER);
        membership.setStatus(MembershipStatus.ACTIVE);
        membership.setJoinedAt(now);
        membershipMapper.insert(membership);
        return membership;
    }

    void updatePostCount(TeamPost post, LocalDateTime now, boolean filled) {
        teamPostMapper.update(null, new LambdaUpdateWrapper<TeamPost>()
                .eq(TeamPost::getId, post.getId())
                .set(TeamPost::getMemberCount, post.getMemberCount() + 1)
                .set(TeamPost::getStatus, filled ? TeamPostStatus.FILLED : TeamPostStatus.RECRUITING)
                .set(TeamPost::getUpdatedAt, now));
    }

    /** BR-24：通过申请后，失效该申请人同帖的待处理邀请（不通知，对方流程刚成功） */
    void invalidateInvitationsOf(long teamPostId, long userId, LocalDateTime now) {
        invitationMapper.update(null, new LambdaUpdateWrapper<Invitation>()
                .eq(Invitation::getTeamPostId, teamPostId)
                .eq(Invitation::getInviteeId, userId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING)
                .set(Invitation::getStatus, InvitationStatus.INVALIDATED)
                .set(Invitation::getInvalidReason, "BR24")
                .set(Invitation::getUpdatedAt, now));
    }

    /** BR-23：满员时失效其余待处理申请/邀请并通知（excludeId 为刚处理的那条） */
    void invalidateAllPendingExcept(long teamPostId, Long excludeApplicationId, String reason, LocalDateTime now) {
        List<Application> apps = applicationMapper.selectList(new LambdaQueryWrapper<Application>()
                .eq(Application::getTeamPostId, teamPostId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)
                .ne(excludeApplicationId != null, Application::getId, excludeApplicationId));
        if (!apps.isEmpty()) {
            applicationMapper.update(null, new LambdaUpdateWrapper<Application>()
                    .eq(Application::getTeamPostId, teamPostId)
                    .eq(Application::getStatus, ApplicationStatus.PENDING)
                    .ne(excludeApplicationId != null, Application::getId, excludeApplicationId)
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
                    "申请已失效", "你在《" + title + "》的加入申请已失效（名额已满）",
                    Map.of("teamPostId", teamPostId, "applicationId", a.getId()));
        }
        for (Invitation i : invs) {
            messageService.create(i.getInviteeId(), MessageType.INVITATION_INVALIDATED,
                    "邀请已失效", "《" + title + "》对你的邀请已失效（名额已满）",
                    Map.of("teamPostId", teamPostId, "invitationId", i.getId()));
        }
    }

    Application requireApplication(long applicationId) {
        Application app = applicationMapper.selectById(applicationId);
        if (app == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "申请不存在");
        }
        return app;
    }

    private void requireAuthor(TeamPost post, long userId) {
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以处理申请");
        }
    }

    private boolean isActiveMember(long teamPostId, long userId) {
        return membershipMapper.selectCount(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, teamPostId)
                .eq(Membership::getUserId, userId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)) > 0;
    }

    private boolean hasPendingApplication(long teamPostId, long userId) {
        return applicationMapper.selectCount(new LambdaQueryWrapper<Application>()
                .eq(Application::getTeamPostId, teamPostId)
                .eq(Application::getApplicantId, userId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)) > 0;
    }

    private boolean hasPendingInvitation(long teamPostId, long userId) {
        return invitationMapper.selectCount(new LambdaQueryWrapper<Invitation>()
                .eq(Invitation::getTeamPostId, teamPostId)
                .eq(Invitation::getInviteeId, userId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING)) > 0;
    }

    private ApplicationDTO toDTO(Application app, PublicUserDTO applicant, MatchDTO match) {
        PublicUserDTO safe = applicant == null
                ? new PublicUserDTO(app.getApplicantId(), "未知用户", null, null, null, List.of())
                : applicant;
        return new ApplicationDTO(app.getId(), safe, app.getReason(), app.getExpectedRole(),
                app.getStatus().name(), app.getCreatedAt(), match);
    }

}
