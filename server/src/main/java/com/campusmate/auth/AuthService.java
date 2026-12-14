package com.campusmate.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.auth.dto.LoginResponse;
import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.user.UserService;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserSession;
import com.campusmate.user.enums.UserRole;
import com.campusmate.user.enums.UserStatus;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSessionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 登录 / 刷新 / 登出（UC-01，00-architecture.md §4.1）。
 * - 登录：openid 由云托管网关注入（X-WX-OPENID），服务端不调 code2session；
 *   首次登录自动建号；ADMIN_OPENIDS 命中则置为 ADMIN（D9）。
 * - 刷新：使用即轮换，旧会话撤销。
 * - 登出：撤销刷新令牌（幂等）。
 */
@Service
public class AuthService {

    private final UserMapper userMapper;
    private final UserSessionMapper sessionMapper;
    private final UserService userService;
    private final JwtService jwtService;
    private final RefreshTokens refreshTokens;
    private final AppProperties props;

    public AuthService(UserMapper userMapper, UserSessionMapper sessionMapper, UserService userService,
                       JwtService jwtService, RefreshTokens refreshTokens, AppProperties props) {
        this.userMapper = userMapper;
        this.sessionMapper = sessionMapper;
        this.userService = userService;
        this.jwtService = jwtService;
        this.refreshTokens = refreshTokens;
        this.props = props;
    }

    @Transactional
    public LoginResponse login(String openid) {
        User user = userService.getOrCreateByOpenid(openid);
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被禁用");
        }
        UserRole role = props.isAdminOpenid(openid) ? UserRole.ADMIN : UserRole.STUDENT;
        user.setRole(role);
        user.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(user);
        return issue(user);
    }

    @Transactional
    public LoginResponse refresh(String rawToken) {
        UserSession session = findSession(rawToken);
        User user = userMapper.selectById(session.getUserId());
        if (user == null || user.getStatus() == UserStatus.DISABLED) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号不可用");
        }
        session.setRevokedAt(LocalDateTime.now()); // 使用即轮换
        sessionMapper.updateById(session);
        return issue(user);
    }

    @Transactional
    public void logout(String rawToken) {
        UserSession session = findSessionOrNull(rawToken);
        if (session != null && session.getRevokedAt() == null) {
            session.setRevokedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
        }
        // 不存在的令牌也返回成功（幂等登出）
    }

    private LoginResponse issue(User user) {
        String accessToken = jwtService.createAccessToken(user.getId(), user.getRole());
        String refreshToken = refreshTokens.generate();
        UserSession session = new UserSession();
        session.setUserId(user.getId());
        session.setRefreshTokenHash(refreshTokens.hash(refreshToken));
        session.setExpiresAt(LocalDateTime.now().plus(props.jwt().refreshTtl()));
        sessionMapper.insert(session);
        return new LoginResponse(accessToken, refreshToken, jwtService.accessTtlSeconds(), userService.me(user.getId()));
    }

    private UserSession findSession(String rawToken) {
        UserSession session = findSessionOrNull(rawToken);
        if (session == null || session.getRevokedAt() != null
                || session.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED, "刷新令牌无效或已过期，请重新登录");
        }
        return session;
    }

    private UserSession findSessionOrNull(String rawToken) {
        String hash = refreshTokens.hash(rawToken);
        return sessionMapper.selectOne(
                new LambdaQueryWrapper<UserSession>().eq(UserSession::getRefreshTokenHash, hash));
    }
}
