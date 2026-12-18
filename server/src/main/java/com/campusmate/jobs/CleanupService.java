package com.campusmate.jobs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.ai.entity.AiCache;
import com.campusmate.ai.mapper.AiCacheMapper;
import com.campusmate.message.entity.Message;
import com.campusmate.message.enums.PushStatus;
import com.campusmate.message.mapper.MessageMapper;
import com.campusmate.notify.NotificationPushService;
import com.campusmate.user.entity.UserSession;
import com.campusmate.user.mapper.UserSessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 内部清理任务（03 §2.6 /internal/jobs/cleanup + retry-pushes，X-JOB-TOKEN）：
 * - ai_cache 过期即删；消息中心 30 天清理只删已读（未读保留，UC-19 A4）；
 * - user_session 过期/撤销超过 7 天删除（01-domain-model.md §3.10）；
 * - 订阅消息推送重试：FAILED 最多 3 次、指数退避（5min/30min，03 §7.2），复用 NotificationPushService.attemptPush。
 * 全部幂等，可重复触发（R-2）。
 */
@Service
public class CleanupService {

    private static final Logger log = LoggerFactory.getLogger(CleanupService.class);

    private final AiCacheMapper aiCacheMapper;
    private final MessageMapper messageMapper;
    private final UserSessionMapper userSessionMapper;
    private final NotificationPushService notificationPush;

    public CleanupService(AiCacheMapper aiCacheMapper, MessageMapper messageMapper,
                          UserSessionMapper userSessionMapper, NotificationPushService notificationPush) {
        this.aiCacheMapper = aiCacheMapper;
        this.messageMapper = messageMapper;
        this.userSessionMapper = userSessionMapper;
        this.notificationPush = notificationPush;
    }

    /** 清理：过期缓存 / 30 天已读消息 / 过期或撤销超 7 天的会话。返回各删除数。 */
    public Map<String, Long> cleanup(LocalDateTime now) {
        long aiCacheDeleted = aiCacheMapper.delete(new LambdaQueryWrapper<AiCache>()
                .lt(AiCache::getExpiresAt, now));
        long messagesDeleted = messageMapper.delete(new LambdaQueryWrapper<Message>()
                .eq(Message::getIsRead, true)
                .lt(Message::getCreatedAt, now.minusDays(30)));
        long sessionsDeleted = userSessionMapper.delete(new LambdaQueryWrapper<UserSession>()
                .and(w -> w.lt(UserSession::getExpiresAt, now.minusDays(7))
                        .or(w2 -> w2.isNotNull(UserSession::getRevokedAt)
                                .lt(UserSession::getRevokedAt, now.minusDays(7)))));
        log.info("清理完成 aiCache={} messages={} sessions={}", aiCacheDeleted, messagesDeleted, sessionsDeleted);
        return Map.of("aiCacheDeleted", aiCacheDeleted, "messagesDeleted", messagesDeleted,
                "sessionsDeleted", sessionsDeleted);
    }

    /** 推送重试：FAILED 且 attempts<3，按指数退避（第 1 次 5min、第 2 次 30min）。返回本次重试数。 */
    public int retryFailedPushes(LocalDateTime now) {
        List<Message> candidates = messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getPushStatus, PushStatus.FAILED)
                .lt(Message::getPushAttempts, 3)
                .le(Message::getCreatedAt, now.minusMinutes(5)));
        int count = 0;
        for (Message message : candidates) {
            int attempts = message.getPushAttempts() == null ? 0 : message.getPushAttempts();
            long backoffMinutes = attempts >= 2 ? 30 : 5;
            if (message.getCreatedAt().isAfter(now.minusMinutes(backoffMinutes))) {
                continue;
            }
            notificationPush.attemptPush(message);
            count++;
        }
        if (count > 0) {
            log.info("订阅消息重试 {} 条", count);
        }
        return count;
    }
}
