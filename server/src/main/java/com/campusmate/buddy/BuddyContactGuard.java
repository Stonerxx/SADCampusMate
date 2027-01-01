package com.campusmate.buddy;

import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** 搭子帖本地隐私校验，与小程序 utils/buddy.js 的常见格式保持一致。 */
final class BuddyContactGuard {
    private static final Pattern PHONE = Pattern.compile(
            "(?:^|\\D)1[\\s.()·_-]*[3-9](?:[\\s.()·_-]*\\d){9}(?!\\d)");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s.()·]+");
    private static final Pattern QQ = Pattern.compile("(?:qq|扣扣|企鹅)(?:号码?|id)?[:,，为是=]*\\d{5,}", Pattern.CASE_INSENSITIVE);
    // 无明确“号 / ID / 冒号”等提示时，要求账号带数字或连接符，避免将微信 WebView 当作账号。
    private static final Pattern WECHAT = Pattern.compile(
            "(?:微-?信|微号|威信|weixin|wechat|(?:^|[^a-z0-9_])[vw]-?x)(?:(?:号码?|id|账号|[:,，为是=-])[:,，为是=-]*|(?=[a-z0-9_-]*[0-9_-]))[a-z0-9][a-z0-9_-]{5,}",
            Pattern.CASE_INSENSITIVE);

    private BuddyContactGuard() {}

    static void check(String text, String field) {
        if (text == null) return;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("[\\u200B-\\u200D\\uFEFF]", "");
        String compact = SEPARATORS.matcher(normalized).replaceAll("");
        if (PHONE.matcher(normalized).find() || QQ.matcher(compact.replace("-", "").replace("_", "")).find()
                || WECHAT.matcher(compact).find()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请移除" + field + "中的联系方式");
        }
    }
}
