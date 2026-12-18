package com.campusmate.common.security;

import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.wechat.WechatAccessTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

/**
 * 文本内容安全（03-api-permissions-events.md §10）：
 * - mode=mock（默认）：直接放行（本地开发）；
 * - mode=wechat：调 wxa/msg_sec_check（v1），errcode=87014 → 422 CONTENT_BLOCKED；
 * - 网络/额度/权限失败按 fail-open 策略（D18，演示期默认 true）：放行 + 告警，否则 502 WECHAT_API_ERROR；
 * - 检查在业务方法开头、任何 DB 写入之前执行，不持行锁（02-state-machines.md §8.1）；
 * - 日志不记录检查原文（AI-PRI-3 精神）。
 */
@Service
public class ContentSafetyService {

    private static final Logger log = LoggerFactory.getLogger(ContentSafetyService.class);

    private static final int BLOCKED_ERRCODE = 87014;

    private final AppProperties props;
    private final WechatAccessTokenProvider tokenProvider;
    private final ObjectMapper mapper;
    private final String apiBase;
    private volatile RestClient rest;

    @org.springframework.beans.factory.annotation.Autowired
    public ContentSafetyService(AppProperties props, ObjectMapper mapper) {
        this(props, mapper, WechatAccessTokenProvider.DEFAULT_API_BASE);
    }

    /** 测试用：可指向本地假服务器。 */
    ContentSafetyService(AppProperties props, ObjectMapper mapper, String apiBase) {
        this.props = props;
        this.mapper = mapper;
        this.apiBase = apiBase;
        this.tokenProvider = new WechatAccessTokenProvider(props.wechat(), mapper, apiBase);
    }

    /**
     * 检查一段用户输入文本。命中违规抛 CONTENT_BLOCKED。
     */
    public void check(String text, String field) {
        if (text == null || text.isBlank()) {
            return;
        }
        String mode = props.contentSecurity() == null ? "mock" : props.contentSecurity().mode();
        if ("mock".equals(mode) || (props.wechat() != null && props.wechat().mock())) {
            return;
        }
        if (!"wechat".equals(mode)) {
            log.warn("内容安全模式未识别（{}），按 fail-open 处理字段 {}", mode, field);
            handleFailOpen("未知模式 " + mode, field);
            return;
        }
        checkViaWechat(text, field);
    }

    private void checkViaWechat(String text, String field) {
        String token = tokenProvider.getAccessToken();
        if (token == null) {
            handleFailOpen("access_token 不可用", field);
            return;
        }
        try {
            String response = rest().post()
                    .uri(uri -> uri.path("/wxa/msg_sec_check")
                            .queryParam("access_token", token).build())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(Map.of("content", text)))
                    .retrieve()
                    .body(String.class);
            JsonNode root = mapper.readTree(response);
            int errcode = root.path("errcode").asInt(-1);
            if (errcode == BLOCKED_ERRCODE) {
                log.warn("内容安全命中 field={}", field);
                throw new BizException(ErrorCode.CONTENT_BLOCKED);
            }
            if (errcode != 0) {
                log.warn("msg_sec_check 返回错误 errcode={} errmsg={}", errcode,
                        root.path("errmsg").asText(""));
                handleFailOpen("errcode=" + errcode, field);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("msg_sec_check 调用异常 field={} cause={}", field, e.getClass().getSimpleName());
            handleFailOpen(e.getClass().getSimpleName(), field);
        }
    }

    private void handleFailOpen(String cause, String field) {
        if (props.contentSecurity() == null || props.contentSecurity().failOpen()) {
            log.warn("内容安全 fail-open 放行 field={} cause={}", field, cause);
            return;
        }
        throw new BizException(ErrorCode.WECHAT_API_ERROR, "内容安全服务不可用，请稍后再试");
    }

    private RestClient rest() {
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
