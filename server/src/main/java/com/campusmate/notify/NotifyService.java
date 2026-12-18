package com.campusmate.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.common.config.AppProperties;
import com.campusmate.notify.dto.SubscribeRequest;
import com.campusmate.notify.dto.TemplateStatus;
import com.campusmate.notify.entity.UserSubscription;
import com.campusmate.notify.mapper.UserSubscriptionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订阅授权计数（03 §2.6/§7.2）：客户端授权后上报（一次授权一次下发），
 * 发送成功时由 NotificationPushService 扣减。
 */
@Service
public class NotifyService {

    private final UserSubscriptionMapper userSubscriptionMapper;
    private final AppProperties props;

    public NotifyService(UserSubscriptionMapper userSubscriptionMapper, AppProperties props) {
        this.userSubscriptionMapper = userSubscriptionMapper;
        this.props = props;
    }

    /** 上报授权：remaining_count 累加（upsert 幂等，(user_id, template_id) 唯一索引兜底）。 */
    @Transactional
    public List<TemplateStatus> subscribe(long userId, SubscribeRequest req) {
        for (SubscribeRequest.TemplateGrant grant : req.templates()) {
            TemplateCode code = TemplateCode.parse(grant.code());
            UserSubscription sub = new UserSubscription();
            sub.setUserId(userId);
            sub.setTemplateId(code.name());
            sub.setRemainingCount(grant.count());
            sub.setLastAuthorizedAt(LocalDateTime.now());
            userSubscriptionMapper.upsertAdd(sub);
        }
        return settings(userId);
    }

    /** 各模板剩余授权次数（消息中心「接收通知」据此补授权缺失的模板，§7.3）。 */
    public List<TemplateStatus> settings(long userId) {
        Map<String, UserSubscription> rows = userSubscriptionMapper.selectList(
                        new LambdaQueryWrapper<UserSubscription>()
                                .eq(UserSubscription::getUserId, userId)).stream()
                .collect(Collectors.toMap(UserSubscription::getTemplateId, Function.identity()));
        return TemplateCode.ALL.stream()
                .map(code -> {
                    UserSubscription row = rows.get(code.name());
                    return new TemplateStatus(code.name(), props.wechat().templateId(code.name()),
                            row == null || row.getRemainingCount() == null ? 0 : row.getRemainingCount());
                })
                .toList();
    }
}
