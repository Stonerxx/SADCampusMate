package com.campusmate.notify;

import com.campusmate.common.error.BizException;
import com.campusmate.message.enums.MessageType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 事件 → 模板映射（03-api-permissions-events.md §7.1/7.2）逐项核对。
 */
class TemplateCodeTest {

    @Test
    void mapsEveryMessageType() {
        assertEquals(TemplateCode.T1, TemplateCode.of(MessageType.APPLICATION_CREATED));
        assertEquals(TemplateCode.T2, TemplateCode.of(MessageType.APPLICATION_APPROVED));
        assertEquals(TemplateCode.T2, TemplateCode.of(MessageType.APPLICATION_REJECTED));
        assertEquals(TemplateCode.T3, TemplateCode.of(MessageType.INVITATION_CREATED));
        assertEquals(TemplateCode.T4, TemplateCode.of(MessageType.INVITATION_ACCEPTED));
        assertEquals(TemplateCode.T4, TemplateCode.of(MessageType.INVITATION_REJECTED));
        assertEquals(TemplateCode.T5, TemplateCode.of(MessageType.APPLICATION_INVALIDATED));
        assertEquals(TemplateCode.T5, TemplateCode.of(MessageType.INVITATION_INVALIDATED));
        assertEquals(TemplateCode.T5, TemplateCode.of(MessageType.POST_EXPIRING));
        assertEquals(TemplateCode.T5, TemplateCode.of(MessageType.POST_EXPIRED));
        assertEquals(TemplateCode.T5, TemplateCode.of(MessageType.MEMBERSHIP_ENDED));
        assertNull(TemplateCode.of(MessageType.SYSTEM));
    }

    @Test
    void parseRejectsUnknownCode() {
        assertEquals(TemplateCode.T1, TemplateCode.parse("T1"));
        assertThrows(BizException.class, () -> TemplateCode.parse("T9"));
        assertThrows(BizException.class, () -> TemplateCode.parse(null));
    }
}
