package com.campusmate.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * 本地/演示模式（WX_MOCK=true）：不访问网络，视为发送成功。
 * 完整走「计数扣减 + push_status=SENT」链路，便于本地验证订阅闭环。
 */
public class MockWechatPushClient implements WechatPushClient {

    private static final Logger log = LoggerFactory.getLogger(MockWechatPushClient.class);

    @Override
    public boolean send(String openid, String templateId, String page, Map<String, String> data) {
        log.debug("mock 订阅消息发送 templateId={} data={}", templateId, data.keySet());
        return true;
    }
}
