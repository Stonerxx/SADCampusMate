package com.campusmate.auth;

import com.campusmate.auth.dto.LoginResponse;
import com.campusmate.auth.dto.RefreshRequest;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（03-api-permissions-events.md §2.1）。
 * openid 来源（00-architecture.md §4.1）：
 * - 云托管：网关注入 X-WX-OPENID（可信，客户端无法伪造）；
 * - 本地：仅 local profile 生效的 X-DEV-OPENID。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final Environment environment;

    public AuthController(AuthService authService, Environment environment) {
        this.authService = authService;
        this.environment = environment;
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(HttpServletRequest request) {
        return ApiResponse.ok(authService.login(resolveOpenid(request)));
    }

    @PostMapping("/refresh")
    public ApiResponse<LoginResponse> refresh(@Valid @RequestBody RefreshRequest req) {
        return ApiResponse.ok(authService.refresh(req.refreshToken()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@Valid @RequestBody RefreshRequest req) {
        authService.logout(req.refreshToken());
        return ApiResponse.ok();
    }

    private String resolveOpenid(HttpServletRequest request) {
        if (environment.matchesProfiles("local")) {
            String devOpenid = request.getHeader("X-DEV-OPENID");
            if (StringUtils.hasText(devOpenid)) {
                return devOpenid.trim();
            }
        }
        String wxOpenid = request.getHeader("X-WX-OPENID");
        if (StringUtils.hasText(wxOpenid)) {
            return wxOpenid.trim();
        }
        throw new BizException(ErrorCode.AUTH_REQUIRED,
                "缺少微信身份（X-WX-OPENID）；本地开发请带 X-DEV-OPENID 请求头");
    }
}
