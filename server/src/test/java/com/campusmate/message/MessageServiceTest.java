package com.campusmate.message;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.message.entity.Message;
import com.campusmate.message.mapper.MessageMapper;
import com.campusmate.notify.NotificationPushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 移除单条消息（03 §2.6）：仅本人、仅已读；未读保留，业务记录不受影响。
 */
@ExtendWith(MockitoExtension.class)
class MessageServiceTest {

    @Mock
    private MessageMapper messageMapper;
    @Mock
    private NotificationPushService notificationPush;
    @Mock
    private JsonUtil json;

    private MessageService service;

    @BeforeEach
    void setUp() {
        service = new MessageService(messageMapper, notificationPush, json);
    }

    private Message message(long id, long userId, boolean read) {
        Message m = new Message();
        m.setId(id);
        m.setUserId(userId);
        m.setIsRead(read);
        return m;
    }

    @Test
    void removeOwnReadMessage() {
        when(messageMapper.selectById(5L)).thenReturn(message(5L, 2L, true));
        service.remove(2L, 5L);
        verify(messageMapper).deleteById(5L);
    }

    @Test
    void removeUnreadIsRejectedAndKept() {
        when(messageMapper.selectById(5L)).thenReturn(message(5L, 2L, false));
        BizException ex = assertThrows(BizException.class, () -> service.remove(2L, 5L));
        assertEquals(ErrorCode.INVALID_STATE_TRANSITION, ex.getCode());
        verify(messageMapper, never()).deleteById(anyLong());
    }

    @Test
    void removeOthersMessageIsNotFound() {
        when(messageMapper.selectById(5L)).thenReturn(message(5L, 9L, true));
        BizException ex = assertThrows(BizException.class, () -> service.remove(2L, 5L));
        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
        verify(messageMapper, never()).deleteById(anyLong());
    }
}
