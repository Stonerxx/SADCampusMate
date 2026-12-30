package com.campusmate.buddy;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.buddy.dto.BuddyContactRequest;
import com.campusmate.buddy.dto.BuddyListQuery;
import com.campusmate.buddy.dto.BuddyPostDTO;
import com.campusmate.buddy.dto.CreateBuddyPostRequest;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 校园搭子（MVP，GitHub #17，03-api-permissions-events.md §2.12）。
 * 不建申请/成员接口：感兴趣者经「私信作者」接口落站内消息（BUDDY_CONTACT），
 * 后续联系复用消息中心（轻量化取舍）。
 */
@RestController
@RequestMapping("/api/v1/buddy-posts")
public class BuddyPostController {

    private final BuddyPostService buddyPostService;

    public BuddyPostController(BuddyPostService buddyPostService) {
        this.buddyPostService = buddyPostService;
    }

    @GetMapping
    public ApiResponse<PageResult<BuddyPostDTO>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(buddyPostService.list(
                new BuddyListQuery(category, status, q, page, size), SecurityUtil.currentUserIdOrNull()));
    }

    @GetMapping("/{id}")
    public ApiResponse<BuddyPostDTO> detail(@PathVariable long id) {
        return ApiResponse.ok(buddyPostService.detail(id, SecurityUtil.currentUserIdOrNull()));
    }

    @PostMapping
    public ApiResponse<BuddyPostDTO> create(@Valid @RequestBody CreateBuddyPostRequest req) {
        return ApiResponse.ok(buddyPostService.create(SecurityUtil.currentUserId(), req));
    }

    @PostMapping("/{id}/close")
    public ApiResponse<BuddyPostDTO> close(@PathVariable long id) {
        return ApiResponse.ok(buddyPostService.close(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/contact")
    public ApiResponse<Void> contact(@PathVariable long id, @Valid @RequestBody BuddyContactRequest req) {
        buddyPostService.contact(SecurityUtil.currentUserId(), id, req.message().trim());
        return ApiResponse.ok();
    }
}
