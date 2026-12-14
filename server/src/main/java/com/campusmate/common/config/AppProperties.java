package com.campusmate.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * 应用配置（application.yml 的 app.* 部分）。
 * 密钥一律来自环境变量（00-architecture.md §3.2），不入库。
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        List<String> adminOpenids,
        ContentSecurity contentSecurity,
        Wechat wechat) {

    public record Jwt(String secret, Duration accessTtl, Duration refreshTtl) {
    }

    public record ContentSecurity(boolean failOpen, String mode) {
    }

    public record Wechat(boolean mock) {
    }

    public boolean isAdminOpenid(String openid) {
        return adminOpenids != null && adminOpenids.contains(openid);
    }
}
