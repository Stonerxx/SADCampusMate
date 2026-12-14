package com.campusmate.user;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人资料接口（03-api-permissions-events.md §2.1）。
 */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService userService;

    public MeController(UserService userService) {
        this.userService = userService;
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
