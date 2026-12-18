package com.campusmate.recruit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.message.MessageService;
import com.campusmate.message.enums.MessageType;
import com.campusmate.post.SeekPostService;
import com.campusmate.post.dto.InviteCandidateDTO;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.PublicUserDTO;
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.enums.PostType;
import com.campusmate.post.enums.SeekPostStatus;
import com.campusmate.post.enums.TeamPostStatus;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.post.PostAssembler;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.recruit.dto.ApproveResultDTO;
import com.campusmate.recruit.dto.CreateInvitationRequest;
import com.campusmate.recruit.dto.InvitationDTO;
import com.campusmate.recruit.dto.MyInvitationDTO;
import com.campusmate.recruit.entity.Application;
import com.campusmate.recruit.entity.Invitation;
import com.campusmate.recruit.entity.Membership;
import com.campusmate.recruit.enums.ApplicationStatus;
import com.campusmate.recruit.enums.InvitationStatus;
import com.campusmate.recruit.enums.MembershipStatus;
import com.campusmate.recruit.mapper.ApplicationMapper;
import com.campusmate.recruit.mapper.InvitationMapper;
import com.campusmate.recruit.mapper.MembershipMapper;
import com.campusmate.user.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 邀请（UC-11/12，02-state-machines.md §5）：
 * - 默认限同课程（D19）：被邀请人的求组帖 targetCourseId 必须等于帖子 courseId；
 * - accept_invitation=false 只拦新邀请，已发出的 PENDING 邀请仍可接受（§3.1）；
 * - 接受邀请走与通过申请相同的名额事务（行锁 + 条件更新）。
 */
@Service
public class InvitationService {

    private final InvitationMapper invitationMapper;
    private final ApplicationMapper applicationMapper;
    private final MembershipMapper membershipMapper;
    private final TeamPostMapper teamPostMapper;
    private final SeekPostMapper seekPostMapper;
    private final UserMapper userMapper;
    private final PostAssembler assembler;
    private final SeekPostService seekPostService;
    private final ApplicationService applicationService;
    private final MessageService messageService;
    private final ContentSafetyService contentSafety;
    private final JsonUtil json;

    public InvitationService(InvitationMapper invitationMapper, ApplicationMapper applicationMapper,
                             MembershipMapper membershipMapper, TeamPostMapper teamPostMapper,
                             SeekPostMapper seekPostMapper, UserMapper userMapper, PostAssembler assembler,
                             SeekPostService seekPostService, ApplicationService applicationService,
                             MessageService messageService, ContentSafetyService contentSafety, JsonUtil json) {
        this.invitationMapper = invitationMapper;
        this.applicationMapper = applicationMapper;
        this.membershipMapper = membershipMapper;
        this.teamPostMapper = teamPostMapper;
        this.seekPostMapper = seekPostMapper;
        this.userMapper = userMapper;
        this.assembler = assembler;
        this.seekPostService = seekPostService;
        this.applicationService = applicationService;
        this.messageService = messageService;
        this.contentSafety = contentSafety;
        this.json = json;
    }

    // ============================== 候选列表 ==============================

    /** 作者视角：可邀请的学生（同课程、ACTIVE、开关开启），按匹配分排序（03 §2.3） */
    public List<InviteCandidateDTO> candidates(long userId, long teamPostId) {
        TeamPost post = teamPostMapper.selectById(teamPostId);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);
        List<SeekPost> seeks = seekPostMapper.selectList(new LambdaQueryWrapper<SeekPost>()
                .eq(SeekPost::getTargetCourseId, post.getCourseId())
                .eq(SeekPost::getStatus, SeekPostStatus.ACTIVE)
                .eq(SeekPost::getAcceptInvitation, true)
                .ne(SeekPost::getAuthorId, userId)
                .orderByDesc(SeekPost::getCreatedAt));

        List<InviteCandidateDTO> result = new ArrayList<>();
        for (SeekPost seek : seeks) {
            // 已是成员或有待处理申请/邀请的不出现在候选里（避免流程冲突）
            if (isActiveMember(teamPostId, seek.getAuthorId())
                    || hasPendingApplication(teamPostId, seek.getAuthorId())
                    || hasPendingInvitation(teamPostId, seek.getAuthorId())) {
                continue;
            }
            List<String> skills = assembler.postSkills(PostType.SEEK, seek.getId());
            List<String> slots = json.readStringList(seek.getTimeSlots());
            MatchDTO match = seekPostService.match(post, seek, skills, slots);
            result.add(new InviteCandidateDTO(seek.getId(), seek.getTitle(),
                    assembler.user(seek.getAuthorId()), seek.getExpectedRole(), skills, slots, match));
        }
        result.sort(Comparator.comparing((InviteCandidateDTO c) -> c.match().score()).reversed()
                .thenComparing(InviteCandidateDTO::seekPostId, Comparator.reverseOrder()));
        return result;
    }

    // ============================== 发出邀请 ==============================

    @Transactional
    public InvitationDTO invite(long userId, long teamPostId, CreateInvitationRequest req) {
        contentSafety.check(req.message(), "message");
        TeamPost post = teamPostMapper.selectByIdForUpdate(teamPostId);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);

        SeekPost seek = seekPostMapper.selectById(req.seekPostId());
        if (seek == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "求组帖不存在");
        }
        if (seek.getStatus() != SeekPostStatus.ACTIVE) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "对方求组帖不在有效状态");
        }
        if (!Boolean.TRUE.equals(seek.getAcceptInvitation())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "对方暂不接受邀请");
        }
        if (!seek.getTargetCourseId().equals(post.getCourseId())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "只能邀请目标课程相同的学生（D19）");
        }
        long inviteeId = seek.getAuthorId();
        if (inviteeId == userId) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能邀请自己");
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
        if (isActiveMember(teamPostId, inviteeId)) {
            throw new BizException(ErrorCode.ALREADY_MEMBER);
        }
        if (hasPendingInvitation(teamPostId, inviteeId)) {
            throw new BizException(ErrorCode.DUPLICATE_INVITATION);
        }
        if (hasPendingApplication(teamPostId, inviteeId)) {
            throw new BizException(ErrorCode.PENDING_CONFLICT, "该帖已有该学生的待处理申请，请先处理");
        }

        Invitation inv = new Invitation();
        inv.setTeamPostId(teamPostId);
        inv.setInviterId(userId);
        inv.setInviteeId(inviteeId);
        inv.setSeekPostId(seek.getId());
        inv.setRole(req.role().trim());
        inv.setMessage(req.message() == null || req.message().isBlank() ? null : req.message().trim());
        inv.setStatus(InvitationStatus.PENDING);
        invitationMapper.insert(inv);

        var inviter = userMapper.selectById(userId);
        messageService.create(inviteeId, MessageType.INVITATION_CREATED,
                "收到组队邀请",
                (inviter == null ? "有人" : inviter.getNickname()) + " 邀请你加入《" + post.getTitle() + "》",
                Map.of("teamPostId", teamPostId, "invitationId", inv.getId()));
        return toDTO(inv, assembler.user(inviteeId));
    }

    // ============================== 查询 ==============================

    public List<InvitationDTO> listForPost(long userId, long teamPostId) {
        TeamPost post = teamPostMapper.selectById(teamPostId);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        requireAuthor(post, userId);
        List<Invitation> invs = invitationMapper.selectList(new LambdaQueryWrapper<Invitation>()
                .eq(Invitation::getTeamPostId, teamPostId)
                .orderByDesc(Invitation::getCreatedAt));
        List<InvitationDTO> result = new ArrayList<>();
        for (Invitation inv : invs) {
            result.add(toDTO(inv, assembler.user(inv.getInviteeId())));
        }
        return result;
    }

    public PageResult<MyInvitationDTO> listMine(long userId, long pageNo, long size) {
        Page<Invitation> page = invitationMapper.selectPage(new Page<>(pageNo, size),
                new LambdaQueryWrapper<Invitation>()
                        .eq(Invitation::getInviteeId, userId)
                        .orderByDesc(Invitation::getCreatedAt));
        List<Long> postIds = page.getRecords().stream().map(Invitation::getTeamPostId).distinct().toList();
        Map<Long, String> titles = postIds.isEmpty() ? Map.of()
                : teamPostMapper.selectBatchIds(postIds).stream()
                        .collect(java.util.stream.Collectors.toMap(TeamPost::getId, TeamPost::getTitle));
        List<Long> inviterIds = page.getRecords().stream().map(Invitation::getInviterId).distinct().toList();
        Map<Long, PublicUserDTO> inviters = assembler.users(inviterIds);
        return PageResult.of(page, page.getRecords().stream()
                .map(i -> new MyInvitationDTO(i.getId(), i.getTeamPostId(),
                        titles.getOrDefault(i.getTeamPostId(), ""), inviters.get(i.getInviterId()),
                        i.getRole(), i.getMessage(), i.getStatus().name(), i.getCreatedAt()))
                .toList());
    }

    /** 邀请人/被邀请人可看（03 §2.5） */
    public InvitationDTO detail(long userId, long invitationId) {
        Invitation inv = requireInvitation(invitationId);
        if (!inv.getInviterId().equals(userId) && !inv.getInviteeId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看该邀请");
        }
        return toDTO(inv, assembler.user(inv.getInviteeId()));
    }

    // ============================== 接受 / 拒绝 ==============================

    @Transactional
    public ApproveResultDTO accept(long userId, long invitationId) {
        Invitation inv = requireInvitation(invitationId);
        if (!inv.getInviteeId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有被邀请人可以处理邀请");
        }
        TeamPost post = teamPostMapper.selectByIdForUpdate(inv.getTeamPostId());
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        applicationService.checkApprovalGuards(post);

        LocalDateTime now = LocalDateTime.now();
        int rows = invitationMapper.update(null, new LambdaUpdateWrapper<Invitation>()
                .eq(Invitation::getId, invitationId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING)
                .set(Invitation::getStatus, InvitationStatus.ACCEPTED)
                .set(Invitation::getDecidedAt, now)
                .set(Invitation::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "该邀请已被处理");
        }

        // BR-24：失效该学生同帖的待处理申请（不通知，学生流程刚成功）
        applicationMapper.update(null, new LambdaUpdateWrapper<Application>()
                .eq(Application::getTeamPostId, post.getId())
                .eq(Application::getApplicantId, userId)
                .eq(Application::getStatus, ApplicationStatus.PENDING)
                .set(Application::getStatus, ApplicationStatus.INVALIDATED)
                .set(Application::getInvalidReason, "BR24")
                .set(Application::getUpdatedAt, now));

        var membership = applicationService.addMember(post.getId(), userId, now);
        boolean filled = post.getMemberCount() + 1 >= post.getCapacity();
        applicationService.updatePostCount(post, now, filled);

        messageService.create(inv.getInviterId(), MessageType.INVITATION_ACCEPTED,
                "邀请已被接受", "你发出的邀请已被接受，《" + post.getTitle() + "》新增一名成员",
                Map.of("teamPostId", post.getId(), "invitationId", invitationId));
        if (filled) {
            applicationService.invalidateAllPendingExcept(post.getId(), null, "POST_FULL", now);
        }
        return ApproveResultDTO.ofInvitation(invitationId, membership.getId(),
                post.getId(), filled ? "FILLED" : "RECRUITING", post.getMemberCount() + 1);
    }

    @Transactional
    public void reject(long userId, long invitationId) {
        Invitation inv = requireInvitation(invitationId);
        if (!inv.getInviteeId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有被邀请人可以处理邀请");
        }
        TeamPost post = teamPostMapper.selectById(inv.getTeamPostId());
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "帖子不存在");
        }
        if (post.getStatus() == TeamPostStatus.CLOSED || post.getStatus() == TeamPostStatus.EXPIRED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "帖子已关闭/过期，无法处理邀请");
        }
        int rows = invitationMapper.update(null, new LambdaUpdateWrapper<Invitation>()
                .eq(Invitation::getId, invitationId)
                .eq(Invitation::getStatus, InvitationStatus.PENDING)
                .set(Invitation::getStatus, InvitationStatus.REJECTED)
                .set(Invitation::getDecidedAt, LocalDateTime.now())
                .set(Invitation::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "该邀请已被处理");
        }
        messageService.create(inv.getInviterId(), MessageType.INVITATION_REJECTED,
                "邀请被婉拒", "你发出的邀请未被接受",
                Map.of("teamPostId", post.getId(), "invitationId", invitationId));
    }

    // ============================== 内部工具 ==============================

    private Invitation requireInvitation(long invitationId) {
        Invitation inv = invitationMapper.selectById(invitationId);
        if (inv == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "邀请不存在");
        }
        return inv;
    }

    private void requireAuthor(TeamPost post, long userId) {
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以执行此操作");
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

    private InvitationDTO toDTO(Invitation inv, PublicUserDTO invitee) {
        return new InvitationDTO(inv.getId(), invitee, inv.getSeekPostId(), inv.getRole(),
                inv.getMessage(), inv.getStatus().name(), inv.getCreatedAt());
    }
}
