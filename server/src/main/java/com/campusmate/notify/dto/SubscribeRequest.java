package com.campusmate.notify.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 订阅授权上报（03 §2.6/§7.2）：客户端 wx.requestSubscribeMessage 成功后，
 * 上报本次授权的模板编码与次数；服务端 remaining_count 累加。
 */
public record SubscribeRequest(
        @NotEmpty(message = "templates: 至少上报一个模板")
        List<@Valid TemplateGrant> templates) {

    public record TemplateGrant(
            @NotBlank(message = "code: 模板编码不能为空")
            String code,
            @Min(value = 1, message = "count: 至少 1 次")
            @Max(value = 3, message = "count: 单次上报最多 3 次")
            int count) {
    }
}
