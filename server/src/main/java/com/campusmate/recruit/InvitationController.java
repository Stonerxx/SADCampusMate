package com.campusmate.recruit;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.recruit.dto.ApproveResultDTO;
import com.campusmate.recruit.dto.InvitationDTO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邀请操作（03-api-permissions-events.md §2.5）。
 * 发出/列表挂在 /team-posts/{id}/invitations，这里只放单条详情与处理动作。
 */
@RestController
@RequestMapping("/api/v1/invitations")
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @GetMapping("/{id}")
    public ApiResponse<InvitationDTO> detail(@PathVariable long id) {
        return ApiResponse.ok(invitationService.detail(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/accept")
    public ApiResponse<ApproveResultDTO> accept(@PathVariable long id) {
        return ApiResponse.ok(invitationService.accept(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/reject")
    public ApiResponse<Void> reject(@PathVariable long id) {
        invitationService.reject(SecurityUtil.currentUserId(), id);
        return ApiResponse.ok();
    }
}
