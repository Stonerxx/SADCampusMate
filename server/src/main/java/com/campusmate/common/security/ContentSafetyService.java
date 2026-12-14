package com.campusmate.common.security;

import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 文本内容安全（03-api-permissions-events.md §10）：
 * - mode=mock：直接放行（本地开发）；
 * - mode=wechat：TODO 接入 msgSecCheck（云调用），命中 87014 → 422 CONTENT_BLOCKED；
 * - 微信接口失败时按 fail-open 策略放行 + 告警（D18，演示期默认 true）。
 * 检查必须在事务外做（02-state-machines.md §8.1）。
 */
@Service
public class ContentSafetyService {

    private static final Logger log = LoggerFactory.getLogger(ContentSafetyService.class);

    private final AppProperties props;

    public ContentSafetyService(AppProperties props) {
        this.props = props;
    }

    /**
     * 检查一段用户输入文本。命中违规抛 CONTENT_BLOCKED。
     */
    public void check(String text, String field) {
        if (text == null || text.isBlank()) {
            return;
        }
        String mode = props.contentSecurity() == null ? "mock" : props.contentSecurity().mode();
        if ("mock".equals(mode) || props.wechat() != null && props.wechat().mock()) {
            return;
        }
        // TODO(slice-2): 接入微信 msgSecCheck（云调用），网络/额度失败按 fail-open 放行
        log.warn("内容安全未接入（mode={}），按 fail-open 放行字段 {}", mode, field);
        if (!props.contentSecurity().failOpen()) {
            throw new BizException(ErrorCode.CONTENT_BLOCKED);
        }
    }
}
