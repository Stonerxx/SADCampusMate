package com.campusmate.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.campusmate.common.config.AppProperties;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.common.wechat.WechatAccessTokenProvider;
import com.campusmate.message.entity.Message;
import com.campusmate.message.enums.PushStatus;
import com.campusmate.message.mapper.MessageMapper;
import com.campusmate.notify.entity.UserSubscription;
import com.campusmate.notify.mapper.UserSubscriptionMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 订阅消息推送（03-api-permissions-events.md §7）：
 * - 站内消息落库后、业务事务提交后触发（不阻塞业务事务，P-7 事件触发到下发 P95<3s）；
 * - 一次授权一次下发：发送成功 remaining_count--（条件更新防超扣）；
 * - 模板未配置/无授权/次数用尽 → push_status=SKIPPED，站内消息仍可见（BR-18）；
 * - 发送失败 → FAILED + attempts 计数；重试（最多 3 次、指数退避）由切片③任务复用 {@link #attemptPush}。
 * - 微信调用在事务外进行（02-state-machines.md §8.1）。
 */
@Service
public class NotificationPushService {

    private static final Logger log = LoggerFactory.getLogger(NotificationPushService.class);

    private final AppProperties props;
    private final MessageMapper messageMapper;
    private final UserSubscriptionMapper userSubscriptionMapper;
    private final UserMapper userMapper;
    private final JsonUtil json;
    private final TransactionTemplate txTemplate;
    private final WechatPushClient pushClient;

    public NotificationPushService(AppProperties props, ObjectMapper objectMapper,
                                   PlatformTransactionManager txManager,
                                   MessageMapper messageMapper, UserSubscriptionMapper userSubscriptionMapper,
                                   UserMapper userMapper, JsonUtil json) {
        this.props = props;
        this.messageMapper = messageMapper;
        this.userSubscriptionMapper = userSubscriptionMapper;
        this.userMapper = userMapper;
        this.json = json;
        this.txTemplate = new TransactionTemplate(txManager);
        this.pushClient = props.wechat().mock()
                ? new MockWechatPushClient()
                : new RealWechatPushClient(new WechatAccessTokenProvider(props.wechat(), objectMapper), objectMapper);
    }

    /** 业务事务提交后推送；当前无事务时立即执行（MessageService.create 的调用方可能不开事务）。 */
    public void afterCommit(Message message) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        attemptPush(message);
                    } catch (Exception e) {
                        // 推送链路异常不影响已提交的业务（R-3）；FAILED 重试由切片③任务兜底
                        log.warn("订阅消息推送异常 messageId={} cause={}", message.getId(),
                                e.getClass().getSimpleName());
                    }
                }
            });
        } else {
            attemptPush(message);
        }
    }

    /**
     * 推送一次（afterCommit 与切片③重试共用）。
     * 状态收敛：PENDING → SENT（成功，扣计数）/ FAILED（调用失败，attempts+1）/ SKIPPED（不满足推送条件）。
     */
    public void attemptPush(Message message) {
        TemplateCode code = TemplateCode.of(message.getType());
        if (code == null) {
            return; // SYSTEM 等不推送，保持 SKIPPED
        }
        String templateId = props.wechat().templateId(code.name());
        if (!StringUtils.hasText(templateId)) {
            log.debug("模板未配置，跳过推送 code={} messageId={}", code, message.getId());
            mark(message, PushStatus.SKIPPED, message.getPushAttempts());
            return;
        }
        UserSubscription sub = userSubscriptionMapper.selectOne(new LambdaQueryWrapper<UserSubscription>()
                .eq(UserSubscription::getUserId, message.getUserId())
                .eq(UserSubscription::getTemplateId, code.name()));
        if (sub == null || sub.getRemainingCount() == null || sub.getRemainingCount() <= 0) {
            log.debug("无授权或次数用尽，跳过推送 code={} messageId={}", code, message.getId());
            mark(message, PushStatus.SKIPPED, message.getPushAttempts());
            return;
        }
        User user = userMapper.selectById(message.getUserId());
        if (user == null || !StringUtils.hasText(user.getOpenid())) {
            log.warn("收件人不存在或无 openid，跳过推送 messageId={}", message.getId());
            mark(message, PushStatus.SKIPPED, message.getPushAttempts());
            return;
        }

        // 微信调用在事务外（02 §8.1），不阻塞业务事务
        boolean sent = pushClient.send(user.getOpenid(), templateId, pageOf(message), dataOf(message));
        int attempts = (message.getPushAttempts() == null ? 0 : message.getPushAttempts()) + 1;
        txTemplate.executeWithoutResult(tx -> {
            if (sent) {
                userSubscriptionMapper.decrement(message.getUserId(), code.name());
                mark(message, PushStatus.SENT, attempts);
            } else {
                mark(message, PushStatus.FAILED, attempts);
            }
        });
    }

    private void mark(Message message, PushStatus status, Integer attempts) {
        messageMapper.update(null, new LambdaUpdateWrapper<Message>()
                .eq(Message::getId, message.getId())
                .set(Message::getPushStatus, status)
                .set(Message::getPushAttempts, attempts == null ? 0 : attempts));
    }

    /** 跳转页：payload 里的帖子 id → 详情页；没有则不带 page（仅模板文案）。 */
    private String pageOf(Message message) {
        Map<String, Object> payload = json.readMap(message.getPayload());
        Object teamPostId = payload.get("teamPostId");
        if (teamPostId != null) {
            return "pages/post-detail/post-detail?teamPostId=" + teamPostId;
        }
        Object seekPostId = payload.get("seekPostId");
        if (seekPostId != null) {
            return "pages/post-detail/post-detail?seekPostId=" + seekPostId;
        }
        return null;
    }

    /** 模板字段：thing1=标题、thing2=内容（thing 类字段 ≤20 字）；以公众平台实际模板为准（§7.2）。 */
    private Map<String, String> dataOf(Message message) {
        return Map.of(
                "thing1", truncate(message.getTitle(), 20),
                "thing2", truncate(message.getContent(), 20));
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
