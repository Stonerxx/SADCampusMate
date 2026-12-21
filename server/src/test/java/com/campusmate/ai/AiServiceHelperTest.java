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
    void cleanDraftStripsTrailingPunctuationAndTruncates() {
        assertEquals("我是张三，熟悉 Java", AiService.cleanDraft("  我是张三，熟悉 Java。！  "));
        assertEquals("", AiService.cleanDraft(null));
        String longText = "a".repeat(2000);
        assertEquals(1000, AiService.cleanDraft(longText).length());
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
    void restoreContactsKeepsPlaceholderWhenNoOriginalMatch() {
        // 占位序号超出原文联系方式数 → 保留占位（不编造、不泄露）
        assertEquals("联系【已隐藏联系方式3】即可",
                AiService.restoreContacts("联系【已隐藏联系方式3】即可", "微信 wx_abc123"));
    }
}
