package com.campusmate.notify;

import java.util.Map;

/**
 * 微信订阅消息推送客户端抽象（03 §7.2）：mock 与真实实现可切换（app.wechat.mock）。
 * 真实实现任何失败返回 false、不抛异常——订阅消息只是加速通道，站内消息兜底（BR-18、R-3）。
 */
public interface WechatPushClient {

    /**
     * 发送一次订阅消息。
     *
     * @param data 模板字段值（thing1/thing2 等，以公众平台实际模板为准）；不含手机号/QQ/openid（BR-19）
     * @return 是否发送成功
     */
    boolean send(String openid, String templateId, String page, Map<String, String> data);
}
