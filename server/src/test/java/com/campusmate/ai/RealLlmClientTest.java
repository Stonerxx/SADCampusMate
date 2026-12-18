package com.campusmate.ai;

import com.campusmate.ai.enums.AiScene;
import com.campusmate.common.config.AppProperties;
import com.campusmate.support.FakeHttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RealLlmClient（OpenAI 兼容协议）对假 HTTP 服务器测试：
 * 成功解析 / 非 2xx / 响应格式错误 / 超时，全部走 LlmUnavailableException 降级路径（AI-LAT-3）。
 */
class RealLlmClientTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static AppProperties.Ai config(int port, Duration timeout) {
        return new AppProperties.Ai(false, "http://127.0.0.1:" + port, "test-key", "test-model",
                timeout, 10, 30);
    }

    @Test
    void returnsContentOnSuccess() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":\"你们目标课程相同。\"}}]}")))) {
            RealLlmClient client = new RealLlmClient(config(server.port(), Duration.ofSeconds(3)), MAPPER);
            String out = client.complete(AiScene.MATCH_REASON, "sys", "user");
            assertEquals("你们目标课程相同。", out);
            assertEquals("test-model", client.model());
        }
    }

    @Test
    void throwsWhenMissingApiKey() {
        RealLlmClient client = new RealLlmClient(
                new AppProperties.Ai(false, "http://127.0.0.1:1", "", "test-model",
                        Duration.ofSeconds(3), 10, 30), MAPPER);
        LlmUnavailableException e = assertThrows(LlmUnavailableException.class,
                () -> client.complete(AiScene.POLISH, "sys", "user"));
        assertTrue(e.getMessage().contains("AI_API_KEY"));
    }

    @Test
    void throwsOnHttpError() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("500 Internal Server Error", "{}")))) {
            RealLlmClient client = new RealLlmClient(config(server.port(), Duration.ofSeconds(3)), MAPPER);
            assertThrows(LlmUnavailableException.class,
                    () -> client.complete(AiScene.POLISH, "sys", "user"));
        }
    }

    @Test
    void throwsOnMalformedResponse() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", "{\"choices\":[]}")))) {
            RealLlmClient client = new RealLlmClient(config(server.port(), Duration.ofSeconds(3)), MAPPER);
            assertThrows(LlmUnavailableException.class,
                    () -> client.complete(AiScene.POLISH, "sys", "user"));
        }
    }

    @Test
    void throwsOnTimeout() throws Exception {
        // 服务端 600ms 后才应答，客户端超时 200ms → 走降级
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":\"晚了\"}}]}", 600)))) {
            RealLlmClient client = new RealLlmClient(config(server.port(), Duration.ofMillis(200)), MAPPER);
            assertThrows(LlmUnavailableException.class,
                    () -> client.complete(AiScene.POLISH, "sys", "user"));
        }
    }
}
