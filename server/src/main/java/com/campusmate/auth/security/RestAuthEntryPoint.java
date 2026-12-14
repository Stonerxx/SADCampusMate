package com.campusmate.auth.security;

import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 未认证请求 → 统一 JSON 响应（401 + code，前端按 code 处理）。
 */
@Component
public class RestAuthEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public RestAuthEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object attr = request.getAttribute(JwtAuthFilter.AUTH_ERROR_ATTRIBUTE);
        ErrorCode code = attr instanceof ErrorCode ec ? ec : ErrorCode.AUTH_REQUIRED;
        response.setStatus(code.httpStatus());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, code.defaultMessage()));
    }
}
