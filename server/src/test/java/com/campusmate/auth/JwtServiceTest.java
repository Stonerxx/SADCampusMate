package com.campusmate.auth;

import com.campusmate.common.config.AppProperties;
import com.campusmate.user.enums.UserRole;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * JWT 签发/解析（00-architecture.md §4.1）。
 */
class JwtServiceTest {

    private static final String SECRET = "test-secret-0123456789abcdef0123456789abcdef";

    private JwtService service(Duration accessTtl) {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt(SECRET, accessTtl, Duration.ofDays(7)),
                List.of(),
                new AppProperties.ContentSecurity(true, "mock"),
                new AppProperties.Wechat(true, "", "", Map.of()),
                new AppProperties.Ai(true, "", "", "", Duration.ofSeconds(3), 10, 30),
                new AppProperties.Job("test-job-token"));
        return new JwtService(props);
    }

    @Test
    void roundTrip() {
        JwtService jwt = service(Duration.ofHours(2));
        String token = jwt.createAccessToken(42L, UserRole.ADMIN);
        var claims = jwt.parse(token);
        assertEquals("42", claims.getSubject());
        assertEquals(UserRole.ADMIN.name(), claims.get("role", String.class));
        assertEquals(7200, jwt.accessTtlSeconds());
    }

    @Test
    void tamperedTokenRejected() {
        JwtService jwt = service(Duration.ofHours(2));
        String token = jwt.createAccessToken(42L, UserRole.STUDENT);
        assertThrows(JwtException.class, () -> jwt.parse(token + "x"));
    }

    @Test
    void expiredTokenRejected() {
        JwtService jwt = service(Duration.ofSeconds(-1));
        String token = jwt.createAccessToken(42L, UserRole.STUDENT);
        assertThrows(ExpiredJwtException.class, () -> jwt.parse(token));
    }

    @Test
    void shortSecretRejectedAtStartup() {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("too-short", Duration.ofHours(2), Duration.ofDays(7)),
                List.of(),
                new AppProperties.ContentSecurity(true, "mock"),
                new AppProperties.Wechat(true, "", "", Map.of()),
                new AppProperties.Ai(true, "", "", "", Duration.ofSeconds(3), 10, 30),
                new AppProperties.Job("test-job-token"));
        assertThrows(IllegalStateException.class, () -> new JwtService(props));
    }
}
