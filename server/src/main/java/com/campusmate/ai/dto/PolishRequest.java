package com.campusmate.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * AI 润色请求（03 §2.6 / §2.4）：只传用户主动提交的草稿文本（AI-PRI-1）。
 */
public record PolishRequest(
        @NotBlank(message = "text: 草稿文本不能为空")
        @Size(max = 500, message = "text: 草稿最多 500 字")
        String text) {
}
