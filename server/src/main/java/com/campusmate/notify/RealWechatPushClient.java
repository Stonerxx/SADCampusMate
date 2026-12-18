package com.campusmate.notify;

import com.campusmate.common.wechat.WechatAccessTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 真实微信订阅消息推送（云托管/联调环境）：cgi-bin/message/subscribe/send。
 * - access_token 由 {@link WechatAccessTokenProvider} 统一获取（与内容安全共用缓存）；
 * - 任何失败返回 false 不抛异常（R-3）；日志不含 openid（BR-19）；
 * - data 字段以公众平台实际模板为准（03 §7.2）。
 */
public class RealWechatPushClient implements WechatPushClient {

    private static final Logger log = LoggerFactory.getLogger(RealWechatPushClient.class);

    static final String API_BASE = "https://api.weixin.qq.com";

    private final WechatAccessTokenProvider tokenProvider;
    private final ObjectMapper mapper;
    private final String apiBase;
    private volatile RestClient rest;

    public RealWechatPushClient(WechatAccessTokenProvider tokenProvider, ObjectMapper mapper) {
        this(tokenProvider, mapper, API_BASE);
    }

    /** 测试用：可指向本地假服务器。 */
    RealWechatPushClient(WechatAccessTokenProvider tokenProvider, ObjectMapper mapper, String apiBase) {
        this.tokenProvider = tokenProvider;
        this.mapper = mapper;
        this.apiBase = apiBase;
    }

    @Override
    public boolean send(String openid, String templateId, String page, Map<String, String> data) {
        String token = tokenProvider.getAccessToken();
        if (token == null) {
            return false;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("touser", openid);
        body.put("template_id", templateId);
        if (StringUtils.hasText(page)) {
            body.put("page", page);
        }
        Map<String, Object> dataNode = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : data.entrySet()) {
            dataNode.put(e.getKey(), Map.of("value", e.getValue() == null ? "" : e.getValue()));
        }
        body.put("data", dataNode);
        try {
            String response = client().post()
                    .uri(uri -> uri.path("/cgi-bin/message/subscribe/send")
                            .queryParam("access_token", token).build())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            JsonNode root = mapper.readTree(response);
            int errcode = root.path("errcode").asInt(-1);
            if (errcode != 0) {
                log.warn("微信订阅消息发送失败 errcode={} errmsg={}", errcode,
                        root.path("errmsg").asText(""));
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("微信订阅消息调用异常 cause={}", e.getClass().getSimpleName());
            return false;
        }
    }

    private RestClient client() {
        if (rest == null) {
            synchronized (this) {
                if (rest == null) {
                    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
                    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
                    factory.setReadTimeout(Duration.ofSeconds(3));
                    rest = RestClient.builder().baseUrl(apiBase).requestFactory(factory).build();
                }
            }
        }
        return rest;
    }
}
