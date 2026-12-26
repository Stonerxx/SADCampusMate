package com.campusmate.message;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.message.dto.MessageDTO;
import com.campusmate.message.entity.Message;
import com.campusmate.message.enums.MessageType;
import com.campusmate.message.enums.PushStatus;
import com.campusmate.message.mapper.MessageMapper;
import com.campusmate.notify.NotificationPushService;
import com.campusmate.notify.TemplateCode;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 站内消息（UC-19 兜底通道，BR-18 所有事件必须落库）。
 * - create 在业务事务内被调用，本类自身不开事务；
 * - 订阅消息：可推送类型落 PENDING，业务事务提交后由 NotificationPushService 推送（SENT/FAILED/SKIPPED）；
 * - 标题/内容不含手机号/QQ/openid（BR-19，调用方负责内容）。
 */
@Service
public class MessageService {

    private final MessageMapper messageMapper;
    private final NotificationPushService notificationPush;
    private final JsonUtil json;

    public MessageService(MessageMapper messageMapper, NotificationPushService notificationPush, JsonUtil json) {
        this.messageMapper = messageMapper;
        this.notificationPush = notificationPush;
        this.json = json;
    }

    public void create(long userId, MessageType type, String title, String content, Map<String, Object> payload) {
        Message message = new Message();
        message.setUserId(userId);
        message.setType(type);
        message.setTitle(truncate(title, 100));
        message.setContent(truncate(content, 500));
        message.setPayload(payload == null || payload.isEmpty() ? null : json.write(payload));
        message.setIsRead(false);
        message.setPushAttempts(0);
        if (TemplateCode.of(type) == null) {
            message.setPushStatus(PushStatus.SKIPPED); // SYSTEM 等不推送
        } else {
            message.setPushStatus(PushStatus.PENDING); // 业务事务提交后推送（03 §7.2）
        }
        messageMapper.insert(message);
        if (message.getPushStatus() == PushStatus.PENDING) {
            notificationPush.afterCommit(message);
        }
    }

    public PageResult<MessageDTO> list(long userId, boolean unreadOnly, long pageNo, long size) {
        LambdaQueryWrapper<Message> qw = new LambdaQueryWrapper<Message>()
                .eq(Message::getUserId, userId)
                .eq(unreadOnly, Message::getIsRead, false)
                .orderByDesc(Message::getCreatedAt)
                .orderByDesc(Message::getId);
        Page<Message> page = messageMapper.selectPage(new Page<>(pageNo, size), qw);
        return PageResult.of(page, page.getRecords().stream().map(this::toDTO).toList());
    }

    public long unreadCount(long userId) {
        return messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                .eq(Message::getUserId, userId).eq(Message::getIsRead, false));
    }

    public void markRead(long userId, long messageId) {
        Message message = messageMapper.selectById(messageId);
        if (message == null || message.getUserId() == null || userId != message.getUserId()) {
            throw new BizException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        messageMapper.update(null, new LambdaUpdateWrapper<Message>()
                .eq(Message::getId, messageId)
                .eq(Message::getIsRead, false)
                .set(Message::getIsRead, true)
                .set(Message::getReadAt, LocalDateTime.now()));
    }

    public void markAllRead(long userId) {
        messageMapper.update(null, new LambdaUpdateWrapper<Message>()
                .eq(Message::getUserId, userId)
                .eq(Message::getIsRead, false)
                .set(Message::getIsRead, true)
                .set(Message::getReadAt, LocalDateTime.now()));
    }

    /**
     * 移除单条已读消息（03 §2.6）：仅本人、仅已读（UC-19）。
     * 只删消息副本，不触碰申请/邀请等业务记录（BR-18 的对象仍在原表）。
     */
    public void remove(long userId, long messageId) {
        Message message = messageMapper.selectById(messageId);
        if (message == null || message.getUserId() == null || userId != message.getUserId()) {
            throw new BizException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        if (!Boolean.TRUE.equals(message.getIsRead())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "只能移除已读消息");
        }
        messageMapper.deleteById(messageId);
    }

    private MessageDTO toDTO(Message message) {
        return new MessageDTO(message.getId(), message.getType().name(), message.getTitle(),
                message.getContent(), json.readMap(message.getPayload()),
                Boolean.TRUE.equals(message.getIsRead()), message.getCreatedAt());
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
