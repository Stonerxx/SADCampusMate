package com.campusmate.common.wechat;

import com.campusmate.common.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 微信 access_token 获取 + 内存缓存（提前 60s 过期，单实例够用）。
 * 订阅消息推送（RealWechatPushClient）与内容安全（ContentSafetyService）共用。
 * 失败返回 null、不抛异常——调用方各自降级（R-3）。
 */
public class WechatAccessTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(WechatAccessTokenProvider.class);

    public static final String DEFAULT_API_BASE = "https://api.weixin.qq.com";

    private final AppProperties.Wechat cfg;
    private final ObjectMapper mapper;
    private final String apiBase;
    private volatile RestClient rest;
    private volatile String cachedToken;
    private volatile long tokenExpiresAtMillis;

    public WechatAccessTokenProvider(AppProperties.Wechat cfg, ObjectMapper mapper) {
        this(cfg, mapper, DEFAULT_API_BASE);
    }

    /** 测试用：可指向本地假服务器。 */
    public WechatAccessTokenProvider(AppProperties.Wechat cfg, ObjectMapper mapper, String apiBase) {
        this.cfg = cfg;
        this.mapper = mapper;
        this.apiBase = apiBase;
    }

    public String getAccessToken() {
        if (!StringUtils.hasText(cfg.appId()) || !StringUtils.hasText(cfg.secret())) {
            log.warn("WX_APPID/WX_SECRET 未配置，微信接口不可用");
            return null;
        }
        if (cachedToken != null && System.currentTimeMillis() < tokenExpiresAtMillis) {
            return cachedToken;
        }
        synchronized (this) {
            if (cachedToken != null && System.currentTimeMillis() < tokenExpiresAtMillis) {
                return cachedToken;
            }
            try {
                String response = client().get()
                        .uri(uri -> uri.path("/cgi-bin/token")
                                .queryParam("grant_type", "client_credential")
                                .queryParam("appid", cfg.appId())
                                .queryParam("secret", cfg.secret()).build())
                        .retrieve()
                        .body(String.class);
                JsonNode root = mapper.readTree(response);
                String token = root.path("access_token").asText("");
                int expiresIn = root.path("expires_in").asInt(0);
                if (!StringUtils.hasText(token)) {
                    log.warn("获取 access_token 失败 errcode={} errmsg={}", root.path("errcode").asInt(-1),
                            root.path("errmsg").asText(""));
                    return null;
                }
                cachedToken = token;
                tokenExpiresAtMillis = System.currentTimeMillis() + (expiresIn - 60L) * 1000;
                return token;
            } catch (Exception e) {
                log.warn("获取 access_token 异常 cause={}", e.getClass().getSimpleName());
                return null;
            }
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
