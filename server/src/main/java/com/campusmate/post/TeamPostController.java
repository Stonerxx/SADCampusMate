package com.campusmate.post;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.post.dto.CreateTeamPostRequest;
import com.campusmate.post.dto.MemberDTO;
import com.campusmate.post.dto.PatchTeamPostRequest;
import com.campusmate.post.dto.PostSummaryDTO;
import com.campusmate.post.dto.RepublishTeamPostRequest;
import com.campusmate.post.dto.TeamListQuery;
import com.campusmate.post.dto.TeamPostDetailDTO;
import com.campusmate.recruit.ApplicationService;
import com.campusmate.recruit.ContactService;
import com.campusmate.recruit.InvitationService;
import com.campusmate.recruit.dto.ApplicationDTO;
import com.campusmate.recruit.dto.ApproveResultDTO;
import com.campusmate.recruit.dto.ContactsDTO;
import com.campusmate.recruit.dto.CreateApplicationRequest;
import com.campusmate.recruit.dto.CreateInvitationRequest;
import com.campusmate.recruit.dto.InvitationDTO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 团队招募帖（03-api-permissions-events.md §2.3）。
 * 公开 GET 已在 SecurityConfig 放行；登录态经 SecurityUtil.currentUserIdOrNull() 增强响应。
 */
@RestController
@RequestMapping("/api/v1/team-posts")
public class TeamPostController {

    private final TeamPostService teamPostService;
    private final ApplicationService applicationService;
    private final InvitationService invitationService;
    private final ContactService contactService;

    public TeamPostController(TeamPostService teamPostService, ApplicationService applicationService,
                              InvitationService invitationService, ContactService contactService) {
        this.teamPostService = teamPostService;
        this.applicationService = applicationService;
        this.invitationService = invitationService;
        this.contactService = contactService;
    }

    @GetMapping
    public ApiResponse<PageResult<PostSummaryDTO>> list(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String grade,
            @RequestParam(required = false) String major,
            @RequestParam(required = false) String skill,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean hasSlots,
            @RequestParam(required = false) String timeSlot,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime deadlineBefore,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String keyword, // 前端 Mock 历史参数，兼容保留
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        String query = q != null ? q : keyword;
        TeamListQuery listQuery = new TeamListQuery(courseId, grade, major, skill, status, hasSlots,
                timeSlot, deadlineBefore, query, sort, page, size);
        return ApiResponse.ok(teamPostService.list(listQuery, SecurityUtil.currentUserIdOrNull()));
    }

    @GetMapping("/{id}")
    public ApiResponse<TeamPostDetailDTO> detail(@PathVariable long id,
                                                 @RequestParam(required = false) Long seekPostId) {
        return ApiResponse.ok(teamPostService.detail(id, SecurityUtil.currentUserIdOrNull(), seekPostId));
    }

    @PostMapping
    public ApiResponse<PostSummaryDTO> create(@Valid @RequestBody CreateTeamPostRequest req) {
        return ApiResponse.ok(teamPostService.create(SecurityUtil.currentUserId(), req));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TeamPostDetailDTO> patch(@PathVariable long id,
                                                @Valid @RequestBody PatchTeamPostRequest req) {
        return ApiResponse.ok(teamPostService.patchExpires(SecurityUtil.currentUserId(), id, req));
    }

    @PostMapping("/{id}/pause")
    public ApiResponse<TeamPostDetailDTO> pause(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.pause(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/resume")
    public ApiResponse<TeamPostDetailDTO> resume(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.resume(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/close")
    public ApiResponse<TeamPostDetailDTO> close(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.close(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/end")
    public ApiResponse<TeamPostDetailDTO> end(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.end(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/reopen")
    public ApiResponse<TeamPostDetailDTO> reopen(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.reopen(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/republish")
    public ApiResponse<TeamPostDetailDTO> republish(@PathVariable long id,
                                                    @Valid @RequestBody RepublishTeamPostRequest req) {
        return ApiResponse.ok(teamPostService.republish(SecurityUtil.currentUserId(), id, req));
    }

    @PostMapping("/{id}/leave")
    public ApiResponse<TeamPostDetailDTO> leave(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.leave(SecurityUtil.currentUserId(), id));
    }

    @GetMapping("/{id}/members")
    public ApiResponse<List<MemberDTO>> members(@PathVariable long id) {
        return ApiResponse.ok(teamPostService.members(id));
    }

    /** 唯一返回手机号/QQ 的接口（SEC-3），仅该帖 ACTIVE 成员可访问 */
    @GetMapping("/{id}/contacts")
    public ApiResponse<ContactsDTO> contacts(@PathVariable long id) {
        return ApiResponse.ok(contactService.contactsForPost(id, SecurityUtil.currentUserId()));
    }

    @GetMapping("/{id}/applications")
    public ApiResponse<List<ApplicationDTO>> applications(@PathVariable long id) {
        return ApiResponse.ok(applicationService.listForPost(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/applications")
    public ApiResponse<ApplicationDTO> apply(@PathVariable long id,
                                             @Valid @RequestBody CreateApplicationRequest req) {
        return ApiResponse.ok(applicationService.apply(SecurityUtil.currentUserId(), id, req));
    }

    @GetMapping("/{id}/invite-candidates")
    public ApiResponse<List<com.campusmate.post.dto.InviteCandidateDTO>> inviteCandidates(@PathVariable long id) {
        return ApiResponse.ok(invitationService.candidates(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/invitations")
    public ApiResponse<InvitationDTO> invite(@PathVariable long id,
                                             @Valid @RequestBody CreateInvitationRequest req) {
        return ApiResponse.ok(invitationService.invite(SecurityUtil.currentUserId(), id, req));
    }

    @GetMapping("/{id}/invitations")
    public ApiResponse<List<InvitationDTO>> invitations(@PathVariable long id) {
        return ApiResponse.ok(invitationService.listForPost(SecurityUtil.currentUserId(), id));
    }
}
