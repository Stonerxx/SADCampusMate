package com.campusmate.ai;

import com.campusmate.ai.enums.AiScene;
import com.campusmate.post.dto.MatchFactDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 切片纯函数（03 §8.3）：缓存 key、文案清理、提示词构建、Mock 模板句式。
 * 不依赖 Spring/DB，与 MatchServiceTest 同风格。
 */
class AiServiceHelperTest {

    @Test
    void cacheKeyIsStableAndSceneSensitive() {
        String k1 = AiService.cacheKey(AiScene.POLISH, "你好");
        String k2 = AiService.cacheKey(AiScene.POLISH, "你好");
        assertEquals(k1, k2);
        assertEquals(64, k1.length());
        assertTrue(k1.matches("[0-9a-f]{64}"));
        assertNotEquals(k1, AiService.cacheKey(AiScene.MATCH_REASON, "你好"));
        assertNotEquals(k1, AiService.cacheKey(AiScene.POLISH, "你好啊"));
    }

    @Test
    void cleanDraftStripsTrailingPunctuation() {
        assertEquals("我是张三，熟悉 Java", AiService.cleanDraft("  我是张三，熟悉 Java。！  "));
        assertEquals("", AiService.cleanDraft(null));
        // 不再截断：截断在恢复联系方式后统一执行，见 truncateKeepingContacts 相关用例
        assertEquals(2000, AiService.cleanDraft("a".repeat(2000)).length());
    }

    @Test
    void cleanReasonStripsQuotesAndTruncatesTo80() {
        assertEquals("你们目标课程相同", AiService.cleanReason("“你们目标课程相同”"));
        assertEquals("你们目标课程相同", AiService.cleanReason("\"你们目标课程相同\""));
        String longReason = "很".repeat(100);
        assertEquals(80, AiService.cleanReason(longReason).length());
    }

    @Test
    void matchReasonPromptContainsOnlyFactsAndNames() {
        List<MatchFactDTO> facts = List.of(
                new MatchFactDTO("COURSE_SAME", 30, "目标课程相同"),
                new MatchFactDTO("SKILL_OVERLAP", 19, "技能匹配 3/4"));
        String prompt = AiService.matchReasonPrompt("数据库课程设计", "后端 1 人", "后端", facts);

        assertTrue(prompt.contains("课程：数据库课程设计"));
        assertTrue(prompt.contains("角色需求：后端 1 人"));
        assertTrue(prompt.contains("期望角色：后端"));
        assertTrue(prompt.contains("匹配事实：目标课程相同；技能匹配 3/4"));
        // 事实放在最后，MockLlmClient 依赖该位置提取模板句
        assertTrue(prompt.endsWith("匹配事实：目标课程相同；技能匹配 3/4"));
    }

    @Test
    void mockTemplateFromPromptMatchesTemplateWording() {
        String prompt = "课程：数据库课程设计\n角色需求：后端 1 人\n期望角色：后端\n匹配事实：目标课程相同；技能匹配 3/4";
        assertEquals("你们目标课程相同；技能匹配 3/4。", MockLlmClient.templateFromPrompt(prompt));
        assertEquals("匹配信息还不多，建议先看看课程和技能是否合适。",
                MockLlmClient.templateFromPrompt("课程：数据库课程设计\n匹配事实："));
    }

    @Test
    void maskContactsHidesPhoneQqWechatEmail() {
        String in = "联系我 13812345678，或 QQ 12345678，微信 wx_abc123，邮箱 a@b.com";
        String masked = AiService.maskContacts(in);

        assertTrue(masked.contains("已隐藏联系方式"));
        assertFalse(masked.contains("13812345678"));
        assertFalse(masked.contains("12345678"));
        assertFalse(masked.contains("wx_abc123"));
        assertFalse(masked.contains("a@b.com"));
    }

    @Test
    void maskContactsCoversSeparatedPhoneAndShortWechatLabels() {
        // PR #6 review：分隔符手机号与 vx/wx/威信 标签此前漏打码
        String in = "电话 138-1234-5678 或 138 1234 5678，vx: abc12345，wx: abc67890，威信 xyz98765，邮箱 b@c.com";
        String masked = AiService.maskContacts(in);

        assertTrue(masked.contains("已隐藏联系方式"));
        assertFalse(masked.contains("138-1234-5678"));
        assertFalse(masked.contains("138 1234 5678"));
        assertFalse(masked.contains("abc12345"));
        assertFalse(masked.contains("abc67890"));
        assertFalse(masked.contains("xyz98765"));
        assertFalse(masked.contains("b@c.com"));
    }

    @Test
    void restoreContactsPutsBackOriginalInEncounterOrder() {
        String original = "微信 wx_abc123，电话 13812345678，邮箱 a@b.com";
        String masked = AiService.maskContacts(original);
        String restored = AiService.restoreContacts("你可以通过" + masked + " 联系我", original);

        assertTrue(restored.contains("wx_abc123"));
        assertTrue(restored.contains("13812345678"));
        assertTrue(restored.contains("a@b.com"));
        assertFalse(restored.contains("已隐藏联系方式"));
    }

    @Test
    void restoreContactsRoundTripsSeparatedPhoneAndShortLabels() {
        String original = "电话 138-1234-5678，vx: abc12345，威信 xyz98765";
        String masked = AiService.maskContacts(original);
        String restored = AiService.restoreContacts("加我" + masked + "聊", original);

        assertTrue(restored.contains("138-1234-5678"));
        assertTrue(restored.contains("vx: abc12345"));
        assertTrue(restored.contains("威信 xyz98765"));
        assertFalse(restored.contains("已隐藏联系方式"));
    }

    @Test
    void restoreContactsKeepsPlaceholderWhenNoOriginalMatch() {
        // 占位序号超出原文联系方式数 → 保留占位（不编造、不泄露）
        assertEquals("联系【已隐藏联系方式3】即可",
                AiService.restoreContacts("联系【已隐藏联系方式3】即可", "微信 wx_abc123"));
    }

    @Test
    void truncateKeepingContactsCapsAtLimitWithoutSplittingContact() {
        // PR #6 review：恢复后越过 1000 字上限，且截断点（1000）落在联系方式中间
        // 995 个 a + 11 位手机号 + 10 个 z → 恢复后 1016 字；截断点应回退到手机号之前
        String maskedOut = "a".repeat(995) + "【已隐藏联系方式1】" + "z".repeat(10);
        String original = "电话 13812345678";
        String restored = AiService.restoreContacts(maskedOut, original);
        String out = AiService.truncateKeepingContacts(restored, 1000);

        assertEquals(995, out.length());
        assertEquals("a".repeat(995), out);
        assertFalse(out.contains("138"));
    }

    @Test
    void truncateKeepingContactsPassesThroughUnderLimitAndExactLimit() {
        // 恢复后仍在上限内 → 原样返回
        assertEquals("你好", AiService.truncateKeepingContacts("你好", 1000));
        // 恰好 1000 字 → 不截（自然输出恰好等于上限不误判截断）
        assertEquals(1000, AiService.truncateKeepingContacts("a".repeat(1000), 1000).length());
        // 无联系方式超限 → 普通截断
        assertEquals("a".repeat(1000), AiService.truncateKeepingContacts("a".repeat(1500), 1000));
    }

    @Test
    void maskContactsCoversCaseInsensitiveLabelsAndEmailOverlaps() {
        // PR #6 二轮 review：英文微信标签大小写、邮箱本地部分含手机号/QQ/微信时都要整体打码
        String in = "WeChat: abc12345，Weixin: abc67890，wX: xyz12345，vX: xyz67890，"
                + "邮箱 abc13812345678@qq.com，qq12345@example.com，wx_abc123@example.com";
        String masked = AiService.maskContacts(in);

        for (String raw : List.of("abc12345", "abc67890", "xyz12345", "xyz67890",
                "abc13812345678@qq.com", "qq12345@example.com", "wx_abc123@example.com")) {
            assertFalse(masked.contains(raw), "应打码: " + raw);
        }
        assertFalse(masked.contains("qq.com"));
        assertFalse(masked.contains("example.com"));
        assertTrue(masked.contains("已隐藏联系方式"));
        // 序号与恢复共用同一套 span；完整邮箱恢复为原文，不留下 @域名 尾巴
        assertEquals(in, AiService.restoreContacts(masked, in));
    }
}
