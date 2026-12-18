package com.campusmate.common.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;

/**
 * 固定窗口限流（进程内 Caffeine，03-api-permissions-events.md §9，D17）：
 * 单实例足够，多实例时改 Redis。AI 的每日 10/30 限额由 ai_usage 实现，不在此列。
 */
public class FixedWindowLimiter {

    public record Verdict(boolean allowed, long retryAfterSeconds) {
    }

    private static final class Window {
        long startMillis;
        int count;
    }

    private final Cache<String, Window> cache;

    public FixedWindowLimiter() {
        // 缓存寿命需大于最长窗口（1 小时），否则空闲后窗口被提前重置
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(2))
                .maximumSize(100_000)
                .build();
    }

    /** 同一 key 维度内固定窗口计数：limit 次 / windowSeconds 秒；超限返回重试等待秒数。 */
    public Verdict tryAcquire(String key, int limit, long windowSeconds) {
        Window window = cache.get(key, k -> new Window());
        synchronized (window) {
            long now = System.currentTimeMillis();
            long windowMillis = windowSeconds * 1000;
            if (window.count == 0 || now - window.startMillis >= windowMillis) {
                window.startMillis = now;
                window.count = 1;
                return new Verdict(true, 0);
            }
            window.count++;
            if (window.count <= limit) {
                return new Verdict(true, 0);
            }
            // Retry-After 夹在 [1, windowSeconds]，不越过窗口边界
            long retryAfter = (window.startMillis + windowMillis - now) / 1000 + 1;
            return new Verdict(false, Math.max(1, Math.min(windowSeconds, retryAfter)));
        }
    }
}
