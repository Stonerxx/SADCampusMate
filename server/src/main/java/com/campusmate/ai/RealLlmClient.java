package com.campusmate.ai;

import com.campusmate.ai.enums.AiScene;
import com.campusmate.common.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容 chat/completions 客户端（DeepSeek 等，03 §8.3）。
 * - 超时 app.ai.timeout（默认 3s，AI-LAT-1）；失败一律抛 {@link LlmUnavailableException} 由调用方降级；
 * - 提示词固定模板、不拼接他人数据（AI-PRI-2）；日志不含请求/响应内容（AI-PRI-3）；
 * - thinking 显式关闭（R0 F1/F2，2026-12-25 实验：默认 thinking=high 的推理 token 吃掉输出预算，
 *   10 条润色 4 条产出 0 字；关闭后成本 ÷3.4、延迟 ÷3、截断 4/10→0）；
 * - max_tokens 分场景（R1a/R1b，2026-12-25 实验）：POLISH 300、MATCH_REASON 150。
 */
public class RealLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(RealLlmClient.class);

    private final AppProperties.Ai cfg;
    private final ObjectMapper mapper;
    private volatile RestClient rest;

    public RealLlmClient(AppProperties.Ai cfg, ObjectMapper mapper) {
        this.cfg = cfg;
        this.mapper = mapper;
    }

    /** 分场景输出预算（R1a/R1b 回写）：reason 实测仅用约 20 token，150 足够（安全上限减半）。 */
    private static int maxTokens(AiScene scene) {
        return switch (scene) {
            case POLISH -> 300;
            case MATCH_REASON -> 150;
        };
    }

    @Override
    public String complete(AiScene scene, String systemPrompt, String userPrompt) {
        if (!StringUtils.hasText(cfg.apiKey())) {
            throw new LlmUnavailableException("AI_API_KEY 未配置");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.model());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        body.put("max_tokens", maxTokens(scene));
        body.put("temperature", 0.7);
        body.put("thinking", Map.of("type", "disabled"));
        try {
            String response = client().post().uri("/chat/completions")
                    .header("Authorization", "Bearer " + cfg.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            JsonNode root = mapper.readTree(response);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) {
                throw new LlmUnavailableException("响应缺少 choices[0].message.content");
            }
            return content.asText().trim();
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.warn("LLM 调用失败 scene={} cause={}", scene, e.getClass().getSimpleName());
            throw new LlmUnavailableException("LLM 调用失败: " + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public String model() {
        return cfg.model();
    }

    /** 懒构建：AI_BASE_URL 未配置/非法时在调用期失败并降级，不拖垮启动。 */
    private RestClient client() {
        if (rest == null) {
            synchronized (this) {
                if (rest == null) {
                    HttpClient http = HttpClient.newBuilder().connectTimeout(cfg.timeout()).build();
                    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
                    factory.setReadTimeout(cfg.timeout());
                    rest = RestClient.builder().baseUrl(cfg.baseUrl()).requestFactory(factory).build();
                }
            }
        }
        return rest;
    }
}
