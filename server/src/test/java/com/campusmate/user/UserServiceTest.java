package com.campusmate.user;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.user.dto.ContactRequest;
import com.campusmate.user.dto.UpdateMeRequest;
import com.campusmate.user.entity.User;
import com.campusmate.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * /me 默认时段（03 §8.4）：读取解析、PATCH null=不改、空=清空、非法格式 400。
 * V4 起技能/联系方式为 user 上的 JSON/普通列（user_skill、user_contact 已并入），一并覆盖。
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private ContentSafetyService contentSafety;

    private final JsonUtil json = new JsonUtil(new ObjectMapper());

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(userMapper, contentSafety, json);
    }

    private User user() {
        User u = new User();
        u.setId(2L);
        u.setNickname("小明");
        u.setGrade("2024级");
        u.setMajor("计算机科学与技术");
        u.setSkills("[\"Java\"]");
        u.setTimeSlots("[\"MON_EVENING\",\"WED_EVENING\"]");
        return u;
    }

    @Test
    void meReturnsParsedTimeSlots() {
        when(userMapper.selectById(2L)).thenReturn(user());
        assertEquals(List.of("MON_EVENING", "WED_EVENING"), service.me(2L).timeSlots());
        assertEquals(List.of("Java"), service.me(2L).skills());
    }

    @Test
    void updateMeNullSlotsKeepsExisting() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术", null));
        assertEquals("[\"MON_EVENING\",\"WED_EVENING\"]", u.getTimeSlots());
        verify(userMapper).updateById(u);
    }

    @Test
    void updateMeEmptySlotsClears() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术", List.of()));
        assertEquals("[]", u.getTimeSlots());
        assertEquals(List.of(), service.me(2L).timeSlots());
    }

    @Test
    void updateMeValidSlotsOverwrites() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术",
                List.of("SAT_AM", "SUN_PM", "SAT_AM")));
        assertEquals("[\"SAT_AM\",\"SUN_PM\"]", u.getTimeSlots());
    }

    @Test
    void updateMeInvalidSlotRejected() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        BizException ex = assertThrows(BizException.class, () ->
                service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术",
                        List.of("MON_MORNING"))));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        assertEquals("[\"MON_EVENING\",\"WED_EVENING\"]", u.getTimeSlots());
    }

    @Test
    void replaceSkillsWritesJsonColumn() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        service.replaceSkills(2L, List.of("Java", "Spring Boot", "Java"));
        assertEquals("[\"Java\",\"Spring Boot\"]", u.getSkills());
        verify(userMapper).updateById(u);
    }

    @Test
    void contactRoundTrip() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        service.updateContact(2L, new ContactRequest("13800000000", "12345678", true, false));
        assertEquals("13800000000", u.getPhone());
        assertEquals("12345678", u.getQq());
        assertEquals("13800000000", service.getContact(2L).phone());
        assertFalse(service.getContact(2L).qqVisible());
    }

    @Test
    void contactVisibleWithoutValueRejected() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        BizException ex = assertThrows(BizException.class,
                () -> service.updateContact(2L, new ContactRequest(null, null, true, false)));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }
}
