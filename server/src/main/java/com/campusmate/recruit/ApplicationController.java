package com.campusmate.recruit;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.recruit.dto.ApplicationDTO;
import com.campusmate.recruit.dto.ApproveResultDTO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 申请操作（03-api-permissions-events.md §2.5）。
 * 提交/列表挂在 /team-posts/{id}/applications，这里只放单条详情与审核动作。
 */
@RestController
@RequestMapping("/api/v1/applications")
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @GetMapping("/{id}")
    public ApiResponse<ApplicationDTO> detail(@PathVariable long id) {
        return ApiResponse.ok(applicationService.detail(SecurityUtil.currentUserId(), id,
                SecurityUtil.isAdmin()));
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<ApproveResultDTO> approve(@PathVariable long id) {
        return ApiResponse.ok(applicationService.approve(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/reject")
    public ApiResponse<Void> reject(@PathVariable long id) {
        applicationService.reject(SecurityUtil.currentUserId(), id);
        return ApiResponse.ok();
    }
}
