package com.campusmate.jobs;

import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.post.SeekPostService;
import com.campusmate.post.TeamPostService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 内部定时任务入口（03-api-permissions-events.md §2.6）：
 * 由云托管定时触发器调用，X-JOB-TOKEN 头校验（不走 JWT）；全部幂等可重复触发（R-2）。
 */
@RestController
@RequestMapping("/internal/jobs")
public class JobController {

    private final AppProperties props;
    private final TeamPostService teamPostService;
    private final SeekPostService seekPostService;
    private final CleanupService cleanupService;

    public JobController(AppProperties props, TeamPostService teamPostService,
                         SeekPostService seekPostService, CleanupService cleanupService) {
        this.props = props;
        this.teamPostService = teamPostService;
        this.seekPostService = seekPostService;
        this.cleanupService = cleanupService;
    }

    /** 过期流转：招募帖/求组帖 已过有效期 → EXPIRED（失效待处理项并通知）。 */
    @PostMapping("/expire-posts")
    public ApiResponse<Map<String, Integer>> expirePosts(HttpServletRequest request) {
        checkToken(request);
        LocalDateTime now = LocalDateTime.now();
        return ApiResponse.ok(Map.of(
                "teamPosts", teamPostService.expireOverdue(now),
                "seekPosts", seekPostService.expireOverdue(now)));
    }

    /** 到期提醒：24 小时内到期的帖子 → POST_EXPIRING 消息（每帖一次）。 */
    @PostMapping("/expiry-reminders")
    public ApiResponse<Map<String, Integer>> expiryReminders(HttpServletRequest request) {
        checkToken(request);
        LocalDateTime now = LocalDateTime.now();
        return ApiResponse.ok(Map.of(
                "teamPosts", teamPostService.remindExpiring(now),
                "seekPosts", seekPostService.remindExpiring(now)));
    }

    /** 清理：过期 ai_cache / 30 天已读消息 / 过期或撤销超 7 天会话。 */
    @PostMapping("/cleanup")
    public ApiResponse<Map<String, Long>> cleanup(HttpServletRequest request) {
        checkToken(request);
        return ApiResponse.ok(cleanupService.cleanup(LocalDateTime.now()));
    }

    /** 订阅消息推送重试：FAILED 最多 3 次，指数退避（03 §7.2）。 */
    @PostMapping("/retry-pushes")
    public ApiResponse<Map<String, Integer>> retryPushes(HttpServletRequest request) {
        checkToken(request);
        return ApiResponse.ok(Map.of("retried", cleanupService.retryFailedPushes(LocalDateTime.now())));
    }

    private void checkToken(HttpServletRequest request) {
        String token = request.getHeader("X-JOB-TOKEN");
        String expected = props.job() == null ? "" : props.job().token();
        if (token == null || expected == null
                || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(ErrorCode.FORBIDDEN, "内部任务令牌不正确");
        }
    }
}
