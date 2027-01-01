package com.campusmate.buddy;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.buddy.mapper.BuddyExchangeMapper;
import com.campusmate.buddy.mapper.BuddyExchangeMapper.Row;
import com.campusmate.buddy.mapper.BuddyExchangeMapper.Summary;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.message.MessageService;
import com.campusmate.message.enums.MessageType;
import com.campusmate.recruit.ContactService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class BuddyExchangeService {
    private final BuddyExchangeMapper exchanges;
    private final ContactService contacts;
    private final MessageService messages;

    public BuddyExchangeService(BuddyExchangeMapper exchanges, ContactService contacts, MessageService messages) {
        this.exchanges = exchanges;
        this.contacts = contacts;
        this.messages = messages;
    }

    public PageResult<Summary> list(long viewer, Long postId, Long id, int page, int size) {
        if (page < 1 || size < 1 || size > 50) throw new BizException(ErrorCode.VALIDATION_ERROR);
        return PageResult.of(exchanges.list(new Page<>(page, size), viewer, postId, id));
    }

    // 与留言共用事务，先完成文本审核，再加锁复核帖子状态。
    long request(long postId, long requester, String channel) {
        if (!"OPEN".equals(exchanges.lockPost(postId))) throw stale();
        contacts.requireBuddyChannel(requester, channel);
        try {
            exchanges.insert(postId, requester, channel);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "已有交换记录，本次留言未发送");
        }
        return exchanges.insertedId();
    }

    @Transactional
    public void decide(long viewer, long id, String action, String channel) {
        Row row = exchanges.find(id);
        if (row == null) throw new BizException(ErrorCode.NOT_FOUND);
        boolean author = row.authorId() == viewer;
        if (!author && row.requesterId() != viewer) throw new BizException(ErrorCode.FORBIDDEN);
        String next;
        String title;
        switch (action) {
            case "accept", "reject" -> {
                if (!author) throw new BizException(ErrorCode.FORBIDDEN);
                if (!"PENDING".equals(row.status()) || !"OPEN".equals(exchanges.lockPost(row.postId()))) throw stale();
                if ("accept".equals(action)) {
                    if (!row.channel().equals(channel)) {
                        throw new BizException(ErrorCode.VALIDATION_ERROR, "请确认本次交换的联系方式类型");
                    }
                    contacts.requireBuddyChannel(viewer, channel);
                    next = "ACCEPTED";
                    title = "对方已同意交换联系方式";
                } else {
                    next = "REJECTED";
                    title = "对方已拒绝交换联系方式";
                }
            }
            case "revoke" -> {
                boolean pending = "PENDING".equals(row.status());
                if (pending && author) throw new BizException(ErrorCode.FORBIDDEN);
                if (!pending && !"ACCEPTED".equals(row.status())) throw stale();
                next = "REVOKED";
                title = pending ? "对方已撤回交换申请" : "对方已停止共享联系方式";
            }
            default -> throw new BizException(ErrorCode.VALIDATION_ERROR);
        }
        if (exchanges.transition(id, row.status(), next) != 1) throw stale();
        messages.create(author ? row.requesterId() : row.authorId(), MessageType.BUDDY_EXCHANGE,
                title, "点击查看搭子交换记录", Map.of("exchangeId", id, "buddyPostId", row.postId()));
    }

    void closePending(long postId) {
        exchanges.closePending(postId);
    }

    private BizException stale() {
        return new BizException(ErrorCode.INVALID_STATE_TRANSITION, "帖子或申请状态已变化，请刷新后重试");
    }
}
