package com.campusmate.common.security;

import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.support.FakeHttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内容安全（03 §10）：mock 放行 / 命中 87014 拦截 / fail-open 策略（D18）。
 */
class ContentSafetyServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String TOKEN_OK = "{\"access_token\":\"tok-1\",\"expires_in\":7200}";
    private static final String PASS = "{\"errcode\":0,\"errmsg\":\"ok\"}";
    private static final String BLOCKED = "{\"errcode\":87014,\"errmsg\":\"risky content\"}";

    private static ContentSafetyService service(boolean mock, boolean failOpen, int port) {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("test-secret-0123456789abcdef0123456789abcdef", java.time.Duration.ofHours(2),
                        java.time.Duration.ofDays(7)),
                List.of(), new AppProperties.ContentSecurity(failOpen, mock ? "mock" : "wechat"),
                new AppProperties.Wechat(false, "appid", "secret", Map.of()),
                new AppProperties.Ai(true, "", "", "", java.time.Duration.ofSeconds(3), 10, 30),
                new AppProperties.Job("test-job-token"));
        return new ContentSafetyService(props, MAPPER, "http://127.0.0.1:" + port);
    }

    @Test
    void mockModeAlwaysPasses() {
        ContentSafetyService service = service(true, false, 1);
        assertDoesNotThrow(() -> service.check("任意内容", "title"));
        assertDoesNotThrow(() -> service.check(null, "title"));
    }

    @Test
    void blockedErrcodeThrowsContentBlocked() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", TOKEN_OK),
                new FakeHttpServer.Response("200 OK", BLOCKED)))) {
            ContentSafetyService service = service(false, true, server.port());
            BizException e = assertThrows(BizException.class, () -> service.check("敏感内容", "title"));
            assertEquals(ErrorCode.CONTENT_BLOCKED, e.getCode());
            assertTrue(server.awaitAllServed(5000));
        }
    }

    @Test
    void cleanContentPasses() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", TOKEN_OK),
                new FakeHttpServer.Response("200 OK", PASS)))) {
            ContentSafetyService service = service(false, true, server.port());
            assertDoesNotThrow(() -> service.check("正常内容", "title"));
            assertTrue(server.awaitAllServed(5000));
        }
    }

    @Test
    void networkFailureFailOpenPasses() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("500 Internal Server Error", "{}")))) {
            ContentSafetyService service = service(false, true, server.port());
            assertDoesNotThrow(() -> service.check("正常内容", "title"));
            assertTrue(server.awaitAllServed(5000));
        }
    }

    @Test
    void networkFailureWithFailOpenFalseThrowsWechatApiError() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("500 Internal Server Error", "{}")))) {
            ContentSafetyService service = service(false, false, server.port());
            BizException e = assertThrows(BizException.class, () -> service.check("正常内容", "title"));
            assertEquals(ErrorCode.WECHAT_API_ERROR, e.getCode());
            assertTrue(server.awaitAllServed(5000));
        }
    }
}
