package com.campusmate.notify.dto;

/**
 * 各模板剩余授权次数（03 §2.6）：前端在消息中心「接收通知」时对 remainingCount=0 的模板重新发起授权。
 *
 * @param templateId 服务端配置的真实微信模板 ID；未配置为 null（推送将 SKIPPED）
 */
public record TemplateStatus(String code, String templateId, int remainingCount) {
}
