package com.campusmate.common.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 固定窗口限流（03 §9）：限额内放行、超限拒绝、窗口过后重置；路径段匹配。
 */
class FixedWindowLimiterTest {

    @Test
    void allowsUpToLimitThenDeniesWithRetryAfter() {
        FixedWindowLimiter limiter = new FixedWindowLimiter();
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.tryAcquire("k", 5, 60).allowed(), "第 " + (i + 1) + " 次应放行");
        }
        FixedWindowLimiter.Verdict denied = limiter.tryAcquire("k", 5, 60);
        assertFalse(denied.allowed());
        assertTrue(denied.retryAfterSeconds() >= 1);
        assertTrue(denied.retryAfterSeconds() <= 60);
    }

    @Test
    void windowResetsAfterElapse() throws InterruptedException {
        FixedWindowLimiter limiter = new FixedWindowLimiter();
        assertTrue(limiter.tryAcquire("k2", 2, 1).allowed());
        assertTrue(limiter.tryAcquire("k2", 2, 1).allowed());
        assertFalse(limiter.tryAcquire("k2", 2, 1).allowed());
        Thread.sleep(1100);
        assertTrue(limiter.tryAcquire("k2", 2, 1).allowed(), "窗口过期后应重新计数");
    }

    @Test
    void keysAreIndependent() {
        FixedWindowLimiter limiter = new FixedWindowLimiter();
        for (int i = 0; i < 5; i++) {
            limiter.tryAcquire("a", 5, 60);
        }
        assertFalse(limiter.tryAcquire("a", 5, 60).allowed());
        assertTrue(limiter.tryAcquire("b", 5, 60).allowed(), "不同维度互不影响");
    }

    @Test
    void matchesSegmentPatterns() {
        assertTrue(RateLimitInterceptor.matches("/api/v1/team-posts", "/api/v1/team-posts"));
        assertTrue(RateLimitInterceptor.matches("/api/v1/team-posts/*/applications",
                "/api/v1/team-posts/42/applications"));
        assertFalse(RateLimitInterceptor.matches("/api/v1/team-posts/*/applications",
                "/api/v1/team-posts/42/invitations"));
        assertFalse(RateLimitInterceptor.matches("/api/v1/team-posts", "/api/v1/team-posts/42"));
        assertTrue(RateLimitInterceptor.matches("/api/v1/courses", "/api/v1/courses"));
        assertFalse(RateLimitInterceptor.matches("/api/v1/courses", "/api/v1/courses/7"));
    }
}
