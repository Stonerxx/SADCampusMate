package com.campusmate.auth;

import com.campusmate.common.config.AppProperties;
import com.campusmate.user.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * Access Token（JWT）签发与解析（00-architecture.md §4.1）：
 * sub = user.id，claim role = STUDENT/ADMIN，2 小时有效；openid 不进 JWT。
 * 密钥来自 JWT_SECRET（≥32 字节），启动时校验，避免带病运行。
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final AppProperties.Jwt props;

    public JwtService(AppProperties appProperties) {
        AppProperties.Jwt jwt = appProperties.jwt();
        if (jwt == null || jwt.secret() == null || jwt.secret().length() < 32) {
            throw new IllegalStateException(
                    "app.jwt.secret（环境变量 JWT_SECRET）未配置或长度不足 32 字节，拒绝启动");
        }
        this.key = Keys.hmacShaKeyFor(jwt.secret().getBytes(StandardCharsets.UTF_8));
        this.props = jwt;
    }

    public String createAccessToken(long userId, UserRole role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.accessTtl())))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public long accessTtlSeconds() {
        return props.accessTtl().toSeconds();
    }
}
