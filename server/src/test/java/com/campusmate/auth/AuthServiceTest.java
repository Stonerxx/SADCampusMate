package com.campusmate.auth;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.campusmate.auth.dto.LoginResponse;
import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.user.UserService;
import com.campusmate.user.dto.MeDTO;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSession;
import com.campusmate.user.enums.UserRole;
import com.campusmate.user.enums.UserStatus;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 登录/刷新/登出（00-architecture.md §4.1）：无感建号、ADMIN 白名单、刷新轮换、登出幂等。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserSessionMapper sessionMapper;
    @Mock
    private UserService userService;
    @Mock
    private JwtService jwtService;
    @Mock
    private RefreshTokens refreshTokens;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("test-secret-0123456789abcdef0123456789abcdef",
                        Duration.ofHours(2), Duration.ofDays(7)),
                List.of("admin-openid"),
                new AppProperties.ContentSecurity(true, "mock"),
                new AppProperties.Wechat(true, "", "", Map.of()),
                new AppProperties.Ai(true, "", "", "", Duration.ofSeconds(3), 10, 30),
                new AppProperties.Job("test-job-token"));
        authService = new AuthService(userMapper, sessionMapper, userService, jwtService, refreshTokens, props);
    }

    private User user(long id, String openid, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setOpenid(openid);
        u.setRole(role);
        u.setNickname("微信用户1234");
        u.setStatus(UserStatus.ACTIVE);
        return u;
    }

    @Test
    void loginCreatesSessionAndTokens() {
        when(userService.getOrCreateByOpenid("o1")).thenReturn(user(1L, "o1", UserRole.STUDENT));
        when(jwtService.createAccessToken(1L, UserRole.STUDENT)).thenReturn("jwt-token");
        when(jwtService.accessTtlSeconds()).thenReturn(7200L);
        when(refreshTokens.generate()).thenReturn("rt-raw");
        when(refreshTokens.hash("rt-raw")).thenReturn("rt-hash");
        when(userService.me(1L)).thenReturn(new MeDTO(1L, "微信用户1234", UserRole.STUDENT, null, null, List.of(), List.of(), false));

        LoginResponse resp = authService.login("o1");

        assertEquals("jwt-token", resp.accessToken());
        assertEquals("rt-raw", resp.refreshToken());
        assertEquals(7200L, resp.expiresIn());
        verify(userMapper).updateById(any(User.class));

        ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
        verify(sessionMapper).insert(captor.capture());
        assertEquals("rt-hash", captor.getValue().getRefreshTokenHash());
        assertNotNull(captor.getValue().getExpiresAt());
    }

    @Test
    void loginWithAdminOpenidSetsAdminRole() {
        when(userService.getOrCreateByOpenid("admin-openid")).thenReturn(user(2L, "admin-openid", UserRole.STUDENT));
        when(jwtService.createAccessToken(2L, UserRole.ADMIN)).thenReturn("jwt-token");
        when(jwtService.accessTtlSeconds()).thenReturn(7200L);
        when(refreshTokens.generate()).thenReturn("rt-raw");
        when(refreshTokens.hash("rt-raw")).thenReturn("rt-hash");
        when(userService.me(2L)).thenReturn(new MeDTO(2L, "n", UserRole.ADMIN, null, null, List.of(), List.of(), false));

        authService.login("admin-openid");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        assertEquals(UserRole.ADMIN, captor.getValue().getRole());
    }

    @Test
    void refreshRotatesSession() {
        UserSession old = new UserSession();
        old.setId(9L);
        old.setUserId(1L);
        old.setRefreshTokenHash("rt-hash");
        old.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(refreshTokens.hash("rt-raw")).thenReturn("rt-hash");
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(old);
        when(userMapper.selectById(1L)).thenReturn(user(1L, "o1", UserRole.STUDENT));
        when(jwtService.createAccessToken(1L, UserRole.STUDENT)).thenReturn("jwt-new");
        when(jwtService.accessTtlSeconds()).thenReturn(7200L);
        when(refreshTokens.generate()).thenReturn("rt-new-raw");
        when(refreshTokens.hash("rt-new-raw")).thenReturn("rt-new-hash");
        when(userService.me(1L)).thenReturn(new MeDTO(1L, "n", UserRole.STUDENT, null, null, List.of(), List.of(), false));

        LoginResponse resp = authService.refresh("rt-raw");

        assertEquals("jwt-new", resp.accessToken());
        assertEquals("rt-new-raw", resp.refreshToken());
        assertNotNull(old.getRevokedAt()); // 使用即轮换
        verify(sessionMapper).updateById(old);
        verify(sessionMapper).insert(any(UserSession.class));
    }

    @Test
    void refreshWithUnknownTokenThrows() {
        when(refreshTokens.hash("bad")).thenReturn("bad-hash");
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> authService.refresh("bad"));
        assertEquals(ErrorCode.TOKEN_EXPIRED, e.getCode());
        verify(sessionMapper, never()).insert(any(UserSession.class));
    }

    @Test
    void logoutIsIdempotent() {
        UserSession session = new UserSession();
        session.setId(7L);
        session.setRefreshTokenHash("rt-hash");
        session.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(refreshTokens.hash("rt-raw")).thenReturn("rt-hash");
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);

        authService.logout("rt-raw");
        assertNotNull(session.getRevokedAt());
        verify(sessionMapper).updateById(session);

        // 第二次登出：令牌不存在 → 不抛异常
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        authService.logout("rt-raw");
    }

    @Test
    void disabledUserCannotLogin() {
        User disabled = user(3L, "o3", UserRole.STUDENT);
        disabled.setStatus(UserStatus.DISABLED);
        when(userService.getOrCreateByOpenid("o3")).thenReturn(disabled);

        BizException e = assertThrows(BizException.class, () -> authService.login("o3"));
        assertEquals(ErrorCode.FORBIDDEN, e.getCode());
        verify(userMapper, never()).updateById(any(User.class));
    }
}
