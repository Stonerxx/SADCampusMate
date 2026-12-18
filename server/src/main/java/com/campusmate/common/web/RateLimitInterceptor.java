package com.campusmate.common.web;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * 接口限流（03-api-permissions-events.md §9，D17 建议值）：超限返回 429 + Retry-After。
 * 身份维度：登录用户 > IP（列表类匿名可用 IP，§9「用户/IP」）。
 * AI 接口的每日限额已由 ai_usage 实现，不在此列；/internal/** 不在拦截范围。
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimitInterceptor.class);

    private record Rule(String method, String pattern, int limit, long windowSeconds) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("POST", "/api/v1/auth/login", 20, 60),
            new Rule("POST", "/api/v1/team-posts", 5, 60),
            new Rule("POST", "/api/v1/seek-posts", 5, 60),
            new Rule("POST", "/api/v1/team-posts/*/applications", 10, 60),
            new Rule("POST", "/api/v1/team-posts/*/invitations", 10, 60),
            new Rule("POST", "/api/v1/admin/courses/import", 3, 3600),
            new Rule("GET", "/api/v1/courses", 120, 60),
            new Rule("GET", "/api/v1/team-posts", 120, 60),
            new Rule("GET", "/api/v1/seek-posts", 120, 60),
            new Rule("GET", "/api/v1/messages", 120, 60),
            new Rule("GET", "/api/v1/me/posts", 120, 60),
            new Rule("GET", "/api/v1/me/applications", 120, 60),
            new Rule("GET", "/api/v1/me/invitations", 120, 60));

    private final FixedWindowLimiter limiter = new FixedWindowLimiter();
    private final ObjectMapper objectMapper;

    public RateLimitInterceptor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String method = request.getMethod();
        String path = request.getRequestURI();
        Rule rule = RULES.stream()
                .filter(r -> r.method().equals(method) && matches(r.pattern(), path))
                .findFirst()
                .orElse(null);
        if (rule == null) {
            return true;
        }
        String identity = identity(request);
        FixedWindowLimiter.Verdict verdict = limiter.tryAcquire(
                rule.method() + " " + rule.pattern() + " " + identity, rule.limit(), rule.windowSeconds());
        if (verdict.allowed()) {
            return true;
        }
        log.warn("限流命中 pattern={} limit={} window={}s", rule.pattern(), rule.limit(), rule.windowSeconds());
        response.setStatus(ErrorCode.RATE_LIMITED.httpStatus());
        response.setHeader("Retry-After", String.valueOf(verdict.retryAfterSeconds()));
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ApiResponse.error(ErrorCode.RATE_LIMITED, ErrorCode.RATE_LIMITED.defaultMessage()));
        return false;
    }

    private String identity(HttpServletRequest request) {
        Long userId = SecurityUtil.currentUserIdOrNull();
        return userId != null ? "u:" + userId : "ip:" + clientIp(request);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /** 路径段匹配：* 匹配单个段。 */
    static boolean matches(String pattern, String path) {
        String[] expected = pattern.split("/");
        String[] actual = path.split("/");
        if (expected.length != actual.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (!"*".equals(expected[i]) && !expected[i].equals(actual[i])) {
                return false;
            }
        }
        return true;
    }
}
