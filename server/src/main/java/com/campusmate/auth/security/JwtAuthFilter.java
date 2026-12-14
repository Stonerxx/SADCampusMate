package com.campusmate.auth.security;

import com.campusmate.auth.JwtService;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.user.UserService;
import com.campusmate.user.entity.User;
import com.campusmate.user.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 认证过滤器：
 * - Bearer JWT → 解析出 LoginUser（无 DB 查询，JWT 自包含）；
 * - local profile 且无令牌时，允许 X-DEV-OPENID 直连（开发便利）；
 * - 非 local 环境收到 X-DEV-OPENID 一律忽略并告警（00-architecture.md §4.1）。
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    /** 认证失败原因（TOKEN_EXPIRED / AUTH_REQUIRED），由 RestAuthEntryPoint 转成响应 */
    public static final String AUTH_ERROR_ATTRIBUTE = "authErrorCode";

    private final JwtService jwtService;
    private final UserService userService;
    private final Environment environment;

    public JwtAuthFilter(JwtService jwtService, UserService userService, Environment environment) {
        this.jwtService = jwtService;
        this.userService = userService;
        this.environment = environment;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            try {
                Claims claims = jwtService.parse(header.substring(7));
                long userId = Long.parseLong(claims.getSubject());
                UserRole role = UserRole.valueOf(claims.get("role", String.class));
                setAuthentication(new LoginUser(userId, role));
            } catch (ExpiredJwtException e) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.TOKEN_EXPIRED);
            } catch (JwtException | IllegalArgumentException e) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.AUTH_REQUIRED);
            }
        } else if (environment.matchesProfiles("local")) {
            String devOpenid = request.getHeader("X-DEV-OPENID");
            if (StringUtils.hasText(devOpenid)) {
                User user = userService.getOrCreateByOpenid(devOpenid.trim());
                setAuthentication(new LoginUser(user.getId(), user.getRole()));
            }
        } else if (StringUtils.hasText(request.getHeader("X-DEV-OPENID"))) {
            log.warn("非 local 环境收到 X-DEV-OPENID 头，已忽略: {} {}", request.getMethod(), request.getRequestURI());
        }
        chain.doFilter(request, response);
    }

    private void setAuthentication(LoginUser loginUser) {
        var authentication = new UsernamePasswordAuthenticationToken(
                loginUser, null, List.of(new SimpleGrantedAuthority("ROLE_" + loginUser.role().name())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
