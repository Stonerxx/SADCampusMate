package com.campusmate.user;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.post.TeamPostService;
import com.campusmate.post.dto.PostSummaryDTO;
import com.campusmate.recruit.ApplicationService;
import com.campusmate.recruit.InvitationService;
import com.campusmate.recruit.dto.MyApplicationDTO;
import com.campusmate.recruit.dto.MyInvitationDTO;
import com.campusmate.user.dto.ContactRequest;
import com.campusmate.user.dto.MeDTO;
import com.campusmate.user.dto.MyContactDTO;
import com.campusmate.user.dto.SkillsRequest;
import com.campusmate.user.dto.UpdateMeRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人资料接口（03-api-permissions-events.md §2.1）。
 */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService userService;
    private final TeamPostService teamPostService;
    private final ApplicationService applicationService;
    private final InvitationService invitationService;

    public MeController(UserService userService, TeamPostService teamPostService,
                        ApplicationService applicationService, InvitationService invitationService) {
        this.userService = userService;
        this.teamPostService = teamPostService;
        this.applicationService = applicationService;
        this.invitationService = invitationService;
    }

    /** 我的招募帖 + 求组帖（合并按时间倒序） */
    @GetMapping("/posts")
    public ApiResponse<PageResult<PostSummaryDTO>> myPosts(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(teamPostService.myPosts(SecurityUtil.currentUserId(), page, size));
    }

    /** 我发出的申请 */
    @GetMapping("/applications")
    public ApiResponse<PageResult<MyApplicationDTO>> myApplications(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(applicationService.listMine(SecurityUtil.currentUserId(), page, size));
    }

    /** 我收到的邀请 */
    @GetMapping("/invitations")
    public ApiResponse<PageResult<MyInvitationDTO>> myInvitations(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(invitationService.listMine(SecurityUtil.currentUserId(), page, size));
    }

    @GetMapping
    public ApiResponse<MeDTO> me() {
        return ApiResponse.ok(userService.me(SecurityUtil.currentUserId()));
    }

    @PatchMapping
    public ApiResponse<MeDTO> updateMe(@Valid @RequestBody UpdateMeRequest req) {
        return ApiResponse.ok(userService.updateMe(SecurityUtil.currentUserId(), req));
    }

    @PutMapping("/skills")
    public ApiResponse<MeDTO> replaceSkills(@Valid @RequestBody SkillsRequest req) {
        return ApiResponse.ok(userService.replaceSkills(SecurityUtil.currentUserId(), req.skills()));
    }

    @GetMapping("/contact")
    public ApiResponse<MyContactDTO> getContact() {
        return ApiResponse.ok(userService.getContact(SecurityUtil.currentUserId()));
    }

    @PutMapping("/contact")
    public ApiResponse<MyContactDTO> updateContact(@Valid @RequestBody ContactRequest req) {
        return ApiResponse.ok(userService.updateContact(SecurityUtil.currentUserId(), req));
    }
}
