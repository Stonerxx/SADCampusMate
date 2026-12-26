package com.campusmate.user;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.user.dto.UpdateMeRequest;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSkill;
import com.campusmate.user.mapper.UserContactMapper;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSkillMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * /me 默认时段（03 §8.4）：读取解析、PATCH null=不改、空=清空、非法格式 400。
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserSkillMapper userSkillMapper;
    @Mock
    private UserContactMapper userContactMapper;
    @Mock
    private ContentSafetyService contentSafety;

    private final JsonUtil json = new JsonUtil(new ObjectMapper());

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(userMapper, userSkillMapper, userContactMapper, contentSafety, json);
    }

    private User user() {
        User u = new User();
        u.setId(2L);
        u.setNickname("小明");
        u.setGrade("2024级");
        u.setMajor("计算机科学与技术");
        u.setTimeSlots("[\"MON_EVENING\",\"WED_EVENING\"]");
        return u;
    }

    private void mockSkills() {
        UserSkill skill = new UserSkill();
        skill.setUserId(2L);
        skill.setSkillName("Java");
        when(userSkillMapper.selectList(any())).thenReturn(List.of(skill));
    }

    @Test
    void meReturnsParsedTimeSlots() {
        when(userMapper.selectById(2L)).thenReturn(user());
        mockSkills();
        assertEquals(List.of("MON_EVENING", "WED_EVENING"), service.me(2L).timeSlots());
    }

    @Test
    void updateMeNullSlotsKeepsExisting() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        mockSkills();
        service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术", null));
        assertEquals("[\"MON_EVENING\",\"WED_EVENING\"]", u.getTimeSlots());
        verify(userMapper).updateById(u);
    }

    @Test
    void updateMeEmptySlotsClears() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        mockSkills();
        service.updateMe(2L, new UpdateMeRequest("小明", "2024级", "计算机科学与技术", List.of()));
        assertEquals("[]", u.getTimeSlots());
        assertEquals(List.of(), service.me(2L).timeSlots());
    }

    @Test
    void updateMeValidSlotsOverwrites() {
        User u = user();
        when(userMapper.selectById(2L)).thenReturn(u);
        mockSkills();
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
}
