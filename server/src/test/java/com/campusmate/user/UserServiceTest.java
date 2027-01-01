package com.campusmate.user;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisMapperBuilderAssistant;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.campusmate.buddy.mapper.BuddyExchangeMapper;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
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

    @Mock
    private BuddyExchangeMapper exchanges;
    private UserService service;

    @BeforeEach
    void setUp() {
        // 预热 lambda 列缓存：updateContact 用 LambdaUpdateWrapper 显式 set（含 null），
        // 纯 Mockito 测试没有 Mapper 注册流程，需要手动初始化 User 的表元数据。
        TableInfoHelper.initTableInfo(new MybatisMapperBuilderAssistant(new MybatisConfiguration(), ""), User.class);
        service = new UserService(userMapper, contentSafety, json, exchanges);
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
        User withContact = user();
        withContact.setPhone("13800000000");
        withContact.setQq("12345678");
        withContact.setPhoneVisible(true);
        withContact.setQqVisible(false);
        when(userMapper.lockContact(2L)).thenReturn(u);
        when(userMapper.selectById(2L)).thenReturn(withContact);
        service.updateContact(2L, new ContactRequest("13800000000", "12345678", true, false));
        verify(userMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        assertEquals("13800000000", service.getContact(2L).phone());
        assertFalse(service.getContact(2L).qqVisible());
    }

    @Test
    void contactClearExplicitlySetsNull() {
        User u = user();
        u.setPhone("13800000000");
        u.setQq("12345678");
        when(userMapper.lockContact(2L)).thenReturn(u);
        when(userMapper.selectById(2L)).thenReturn(user());
        ArgumentCaptor<LambdaUpdateWrapper<User>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        service.updateContact(2L, new ContactRequest(null, null, false, false));
        verify(userMapper).update(isNull(), captor.capture());
        verify(exchanges).revokeChanged(2L, "PHONE");
        verify(exchanges).revokeChanged(2L, "QQ");
        // updateById 会忽略 null 字段，清空必须靠 update wrapper 显式 set null（PR #19 评审）
        String sqlSet = captor.getValue().getSqlSet();
        assertTrue(sqlSet.contains("phone"), "SET 子句应包含 phone 列: " + sqlSet);
        assertTrue(sqlSet.contains("qq"), "SET 子句应包含 qq 列: " + sqlSet);
        long nullCount = captor.getValue().getParamNameValuePairs().values().stream()
                .filter(Objects::isNull).count();
        assertEquals(2L, nullCount, "phone/qq 两个参数应为显式 null");
    }

    @Test
    void contactVisibleWithoutValueRejected() {
        User u = user();
        when(userMapper.lockContact(2L)).thenReturn(u);
        BizException ex = assertThrows(BizException.class,
                () -> service.updateContact(2L, new ContactRequest(null, null, true, false)));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        verify(userMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }
}
