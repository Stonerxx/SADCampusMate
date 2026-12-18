package com.campusmate.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 应用配置（application.yml 的 app.* 部分）。
 * 密钥一律来自环境变量（00-architecture.md §3.2），不入库。
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        List<String> adminOpenids,
        ContentSecurity contentSecurity,
        Wechat wechat,
        Ai ai,
        Job job) {

    public record Jwt(String secret, Duration accessTtl, Duration refreshTtl) {
    }

    public record ContentSecurity(boolean failOpen, String mode) {
    }

    /** 微信配置（03 §7.2）：mock=true 不访问网络；订阅模板真实 ID 放 templates（T1–T5），未申请留空。 */
    public record Wechat(boolean mock, String appId, String secret, Map<String, String> templates) {

        public String templateId(String code) {
            return templates == null ? null : templates.get(code);
        }
    }

    /** LLM 配置（03 §8.3 / SRS §7.6）：mock=true 完全离线，密钥走环境变量。 */
    public record Ai(boolean mock, String baseUrl, String apiKey, String model, Duration timeout,
                     int polishDailyLimit, int matchReasonDailyLimit) {
    }

    /** 内部定时任务令牌（X-JOB-TOKEN，03 §2.6）：云托管定时触发器调用 /internal/jobs/* 时携带。 */
    public record Job(String token) {
    }

    public boolean isAdminOpenid(String openid) {
        return adminOpenids != null && adminOpenids.contains(openid);
    }
}
