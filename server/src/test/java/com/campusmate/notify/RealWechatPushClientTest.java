package com.campusmate.notify;

import com.campusmate.common.config.AppProperties;
import com.campusmate.common.wechat.WechatAccessTokenProvider;
import com.campusmate.support.FakeHttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RealWechatPushClient 对假微信服务器测试：
 * 成功 / 用户拒收（errcode!=0）/ token 获取失败 / token 内存缓存复用（R-3：失败返回 false 不抛异常）。
 */
class RealWechatPushClientTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String TOKEN_OK = "{\"access_token\":\"tok-1\",\"expires_in\":7200}";
    private static final String SEND_OK = "{\"errcode\":0,\"errmsg\":\"ok\"}";
    private static final String SEND_REFUSED = "{\"errcode\":43101,\"errmsg\":\"user refuse to accept the msg\"}";

    private static RealWechatPushClient client(int port) {
        AppProperties.Wechat cfg = new AppProperties.Wechat(false, "appid", "secret", Map.of());
        String baseUrl = "http://127.0.0.1:" + port;
        return new RealWechatPushClient(new WechatAccessTokenProvider(cfg, MAPPER, baseUrl), MAPPER, baseUrl);
    }

    @Test
    void sendSuccess() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", TOKEN_OK),
                new FakeHttpServer.Response("200 OK", SEND_OK)))) {
            assertTrue(client(server.port()).send("openid-1", "tmpl-1",
                    "pages/post-detail/post-detail?teamPostId=1",
                    Map.of("thing1", "标题", "thing2", "内容")));
            assertTrue(server.awaitAllServed(5000));
            assertEquals(2, server.requestCount());
        }
    }

    @Test
    void sendRefusedReturnsFalse() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", TOKEN_OK),
                new FakeHttpServer.Response("200 OK", SEND_REFUSED)))) {
            assertFalse(client(server.port()).send("openid-1", "tmpl-1", null, Map.of()));
            assertTrue(server.awaitAllServed(5000));
        }
    }

    @Test
    void tokenFetchFailureReturnsFalse() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("500 Internal Server Error", "{}")))) {
            assertFalse(client(server.port()).send("openid-1", "tmpl-1", null, Map.of()));
            assertTrue(server.awaitAllServed(5000));
        }
    }

    @Test
    void tokenIsCachedAcrossSends() throws Exception {
        // 3 个响应 = token 1 次 + 两次发送；若第二次发送重新取 token 会请求第 4 次（无响应可用）
        try (FakeHttpServer server = new FakeHttpServer(List.of(
                new FakeHttpServer.Response("200 OK", TOKEN_OK),
                new FakeHttpServer.Response("200 OK", SEND_OK),
                new FakeHttpServer.Response("200 OK", SEND_OK)))) {
            RealWechatPushClient push = client(server.port());
            assertTrue(push.send("openid-1", "tmpl-1", null, Map.of()));
            assertTrue(push.send("openid-1", "tmpl-1", null, Map.of()));
            assertTrue(server.awaitAllServed(5000));
            assertEquals(3, server.requestCount(), "token 应只获取一次");
        }
    }

    @Test
    void missingAppIdReturnsFalseWithoutNetwork() {
        AppProperties.Wechat cfg = new AppProperties.Wechat(false, "", "secret", Map.of());
        RealWechatPushClient push = new RealWechatPushClient(
                new WechatAccessTokenProvider(cfg, MAPPER, "http://127.0.0.1:1"), MAPPER,
                "http://127.0.0.1:1");
        assertFalse(push.send("openid-1", "tmpl-1", null, Map.of()));
    }
}
