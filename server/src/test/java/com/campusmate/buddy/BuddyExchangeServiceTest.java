package com.campusmate.buddy;

import com.campusmate.buddy.mapper.BuddyExchangeMapper;
import com.campusmate.buddy.mapper.BuddyExchangeMapper.Row;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.message.MessageService;
import com.campusmate.message.enums.MessageType;
import com.campusmate.recruit.ContactService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BuddyExchangeServiceTest {
    @Mock BuddyExchangeMapper exchanges;
    @Mock ContactService contacts;
    @Mock MessageService messages;
    @InjectMocks BuddyExchangeService service;

    private void pending() {
        when(exchanges.find(1)).thenReturn(new Row(1, 10, 20, 30, "QQ", "PENDING"));
    }

    @Test
    void onlyAuthorCanAccept() {
        pending();
        for (long user : new long[]{20, 40}) {
            var ex = assertThrows(BizException.class, () -> service.decide(user, 1, "accept", "QQ"));
            assertEquals(ErrorCode.FORBIDDEN, ex.getCode());
        }
        verifyNoInteractions(contacts, messages);
    }

    @Test
    void approvalRequiresSameChannelAndNotifiesRequesterWithoutNumber() {
        pending();
        when(exchanges.lockPost(10)).thenReturn("OPEN");
        when(exchanges.transition(1, "PENDING", "ACCEPTED")).thenReturn(1);
        assertThrows(BizException.class, () -> service.decide(30, 1, "accept", "PHONE"));
        service.decide(30, 1, "accept", "QQ");
        verify(contacts).requireBuddyChannel(30, "QQ");
        verify(messages).create(eq(20L), eq(MessageType.BUDDY_EXCHANGE), anyString(), anyString(),
                eq(Map.of("exchangeId", 1L, "buddyPostId", 10L)));
    }

    @Test
    void lostRaceDoesNotSendNotification() {
        pending();
        when(exchanges.lockPost(10)).thenReturn("OPEN");
        when(exchanges.transition(1, "PENDING", "ACCEPTED")).thenReturn(0);
        var ex = assertThrows(BizException.class, () -> service.decide(30, 1, "accept", "QQ"));
        assertEquals(ErrorCode.INVALID_STATE_TRANSITION, ex.getCode());
        verifyNoInteractions(messages);
    }

    @Test
    void closedPostCannotReceiveNewRequests() {
        when(exchanges.lockPost(10)).thenReturn("CLOSED");
        assertThrows(BizException.class, () -> service.request(10, 20, "PHONE"));
        verifyNoInteractions(contacts, messages);
    }
}
