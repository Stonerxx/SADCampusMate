package com.campusmate.notify;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.notify.dto.SubscribeRequest;
import com.campusmate.notify.dto.TemplateStatus;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 订阅消息授权（03-api-permissions-events.md §2.6）：
 * 客户端 wx.requestSubscribeMessage 成功后上报；授权只加不减，发送成功时服务端扣减（一次授权一次下发）。
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotifyService notifyService;

    public NotificationController(NotifyService notifyService) {
        this.notifyService = notifyService;
    }

    @PostMapping("/subscribe")
    public ApiResponse<List<TemplateStatus>> subscribe(@Valid @RequestBody SubscribeRequest req) {
        return ApiResponse.ok(notifyService.subscribe(SecurityUtil.currentUserId(), req));
    }

    @GetMapping("/settings")
    public ApiResponse<List<TemplateStatus>> settings() {
        return ApiResponse.ok(notifyService.settings(SecurityUtil.currentUserId()));
    }
}
