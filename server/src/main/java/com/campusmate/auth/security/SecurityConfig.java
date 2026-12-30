package com.campusmate.auth.security;

import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;

/**
 * 安全配置（00-architecture.md §4.1、03-api-permissions-events.md §4 权限矩阵）：
 * - 无状态 JWT；公开端点 = 健康检查 + 登录/刷新 + 课程目录 GET + 帖子列表/详情/成员公开信息
 *   + 搭子广场/详情 GET（匿名可看，03 §2.12）；
 * - /team-posts/{id}/contacts 不在此列——必须是 ACTIVE 成员（后续 ContactService 校验）；
 * - /internal/** 留给定时任务，由 X-JOB-TOKEN 校验（job 模块实现），不走 JWT。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final RestAuthEntryPoint restAuthEntryPoint;
    private final ObjectMapper objectMapper;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter, RestAuthEntryPoint restAuthEntryPoint,
                          ObjectMapper objectMapper) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.restAuthEntryPoint = restAuthEntryPoint;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/health").permitAll()
                        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/refresh").permitAll()
                        // 公开只读（D11：列表 + 详情公开字段）
                        .requestMatchers(HttpMethod.GET, "/api/v1/courses", "/api/v1/courses/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/team-posts",
                                "/api/v1/team-posts/*", "/api/v1/team-posts/*/members").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/seek-posts", "/api/v1/seek-posts/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/buddy-posts", "/api/v1/buddy-posts/*").permitAll()
                        .requestMatchers("/internal/**").permitAll()
                        // Swagger（仅 local profile 开启）
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(restAuthEntryPoint)
                        .accessDeniedHandler((request, response, ex) -> {
                            response.setStatus(ErrorCode.FORBIDDEN.httpStatus());
                            response.setContentType("application/json;charset=UTF-8");
                            objectMapper.writeValue(response.getWriter(),
                                    ApiResponse.error(ErrorCode.FORBIDDEN, ErrorCode.FORBIDDEN.defaultMessage()));
                        }))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
