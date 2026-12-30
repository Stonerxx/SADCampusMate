package com.campusmate.ai;

import com.campusmate.ai.dto.MatchReasonRequest;
import com.campusmate.ai.dto.MatchReasonResponse;
import com.campusmate.ai.dto.PolishRequest;
import com.campusmate.ai.dto.PolishResponse;
import com.campusmate.ai.entity.AiCache;
import com.campusmate.ai.mapper.AiCacheMapper;
import com.campusmate.ai.mapper.AiUsageMapper;
import com.campusmate.common.config.AppProperties;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.course.entity.Course;
import com.campusmate.course.mapper.CourseMapper;
import com.campusmate.post.SeekPostService;
import com.campusmate.post.TeamPostService;
import com.campusmate.post.dto.MatchDTO;
import com.campusmate.post.dto.MatchFactDTO;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.post.mapper.TeamPostMapper;
import com.campusmate.support.FakeHttpServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiService 集成口径测试（不启动 Spring）：真实 RealLlmClient + 假 HTTP 服务器，
 * 验证"发给第三方 LLM 的请求体不含原文联系方式、响应按请求方原文恢复"（AI-PRI-1）。
 */
@ExtendWith(MockitoExtension.class)
class AiServiceTest {

    @Mock
    private TeamPostService teamPostService;
    @Mock
    private SeekPostService seekPostService;
    @Mock
    private TeamPostMapper teamPostMapper;
    @Mock
    private SeekPostMapper seekPostMapper;
    @Mock
    private CourseMapper courseMapper;
    @Mock
    private AiCacheMapper aiCacheMapper;
    @Mock
    private AiUsageMapper aiUsageMapper;
    @Mock
    private PlatformTransactionManager txManager;

    private AiService newService(int port) {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("test-secret-0123456789abcdef0123456789abcdef",
                        Duration.ofHours(2), Duration.ofDays(7)),
                List.of("admin-openid"),
                new AppProperties.ContentSecurity(true, "mock"),
                new AppProperties.Wechat(true, "", "", Map.of()),
                new AppProperties.Ai(false, "http://127.0.0.1:" + port, "test-key", "test-model",
                        Duration.ofSeconds(3), 10, 30),
                new AppProperties.Job("test-job-token"));
        return new AiService(props, new ObjectMapper(), txManager, teamPostService, seekPostService,
                teamPostMapper, seekPostMapper, courseMapper, aiCacheMapper, aiUsageMapper,
                new JsonUtil(new ObjectMapper()));
    }

    @Test
    void polishSendsMaskedDraftAndRestoresForRequester() throws Exception {
        // 假 LLM 保留全部占位符，并交换前两种联系方式的顺序。
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":"
                + "\"请通过【已隐藏联系方式2】或【已隐藏联系方式1】联系我，"
                + "也可以用【已隐藏联系方式3】、【已隐藏联系方式4】、【已隐藏联系方式5】、"
                + "【已隐藏联系方式6】、【已隐藏联系方式7】、【已隐藏联系方式8】、"
                + "【已隐藏联系方式9】或【已隐藏联系方式10】\"}}]}")))) {
            AiService service = newService(server.port());
            // 命名锁成功、当日用量 0（selectCount 默认 0）、无缓存命中（selectOne 默认 null）
            when(aiUsageMapper.getLock(anyString(), anyInt())).thenReturn(1);

            String original = "电话 138-1234-5678，vx: abc12345，微信 wx_abc123，邮箱 a@b.com，"
                    + "QQ 12345678，WeChat: abc67890，Weixin: xyz12345，"
                    + "邮箱 abc13812345678@qq.com，邮箱 qq12345@example.com，邮箱 wx_abc123@example.com";
            PolishResponse resp = service.polish(1L, new PolishRequest(original));

            assertTrue(server.awaitAllServed(2000), "假服务器应收到 1 个请求");
            assertEquals(1, server.requestCount());
            String body = server.requestBodies().get(0);
            // AI-PRI-1：请求体不含任何原文联系方式（含分隔符手机号与 vx/wx 标签）
            assertFalse(body.contains("138-1234-5678"), "请求体不得含手机号原文: " + body);
            assertFalse(body.contains("abc12345"));
            assertFalse(body.contains("wx_abc123"));
            assertFalse(body.contains("a@b.com"));
            assertFalse(body.contains("12345678"));
            assertFalse(body.contains("abc67890"));
            assertFalse(body.contains("xyz12345"));
            assertFalse(body.contains("abc13812345678@qq.com"));
            assertFalse(body.contains("qq12345@example.com"));
            assertFalse(body.contains("wx_abc123@example.com"));
            assertFalse(body.contains("qq.com"));
            assertFalse(body.contains("example.com"));
            assertTrue(body.contains("已隐藏联系方式"), "请求体应为打码版: " + body);
            // 响应按请求方原文恢复占位
            assertEquals("请通过vx: abc12345或138-1234-5678联系我，也可以用微信 wx_abc123、"
                    + "a@b.com、QQ 12345678、WeChat: abc67890、Weixin: xyz12345、"
                    + "abc13812345678@qq.com、qq12345@example.com或wx_abc123@example.com", resp.suggestion());
            assertEquals("LLM", resp.source());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"联系方式已隐藏", "【已隐藏联系方式2】", "【已隐藏联系方式1】【已隐藏联系方式1】"})
    void polishRejectsChangedContactPlaceholders(String output) throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":\"" + output + "\"}}]}")))) {
            AiService service = newService(server.port());
            when(aiUsageMapper.getLock(anyString(), anyInt())).thenReturn(1);

            BizException error = assertThrows(BizException.class,
                    () -> service.polish(1L, new PolishRequest("找队友，邮箱 a@b.com")));

            assertEquals(ErrorCode.LLM_UNAVAILABLE, error.getCode());
            verify(aiCacheMapper, never()).insert(any(AiCache.class));
        }
    }

    /** R0 回写：请求体必须显式关闭 thinking，polish max_tokens=300（R1a），提示词为 v2 压缩版（R2）。 */
    @Test
    void polishRequestCarriesThinkingDisabledAndV2Prompt() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":\"润色后的草稿\"}}]}")))) {
            AiService service = newService(server.port());
            when(aiUsageMapper.getLock(anyString(), anyInt())).thenReturn(1);

            service.polish(1L, new PolishRequest("大家好，我擅长java，想找队友"));

            assertTrue(server.awaitAllServed(2000), "假服务器应收到 1 个请求");
            JsonNode body = new ObjectMapper().readTree(server.requestBodies().get(0));
            assertEquals("disabled", body.path("thinking").path("type").asText(),
                    "请求体必须含 thinking=disabled: " + body);
            assertEquals(300, body.path("max_tokens").asInt(), "polish max_tokens 应为 300: " + body);
            String system = body.path("messages").path(0).path("content").asText();
            assertTrue(system.contains("禁止新增任何事实"), "polish 提示词应为 v2 压缩版: " + system);
            // PR #19 评审：占位符逐字保留约束必须留在提示词里（输出占位符不一致 → 服务器 503）
            assertTrue(system.contains("已隐藏联系方式"), "polish 提示词必须含占位符保留约束: " + system);
        }
    }

    /** R1b 回写：match-reason max_tokens=150；提示词 v2（禁止编造措辞）。 */
    @Test
    void matchReasonRequestCarriesMaxTokens150AndV2Prompt() throws Exception {
        try (FakeHttpServer server = new FakeHttpServer(List.of(new FakeHttpServer.Response(
                "200 OK", "{\"choices\":[{\"message\":{\"content\":\"目标课程相同，推荐加入\"}}]}")))) {
            AiService service = newService(server.port());
            when(aiUsageMapper.getLock(anyString(), anyInt())).thenReturn(1);
            when(teamPostService.viewerMatch(1L, 10L, null)).thenReturn(new MatchDTO(
                    49, List.of(new MatchFactDTO("COURSE_SAME", 30, "目标课程相同"),
                    new MatchFactDTO("SKILL_OVERLAP", 19, "技能匹配 3/4")),
                    "理由", "TEMPLATE", "SEEK_POST", 100));
            TeamPost post = new TeamPost();
            post.setCourseId(10L);
            post.setRoleRequirements("后端 1 人");
            when(teamPostMapper.selectById(10L)).thenReturn(post);
            Course course = new Course();
            course.setName("数据库课程设计");
            when(courseMapper.selectById(10L)).thenReturn(course);

            MatchReasonResponse resp = service.matchReason(1L, new MatchReasonRequest(10L, null));

            assertTrue(server.awaitAllServed(2000), "假服务器应收到 1 个请求");
            JsonNode body = new ObjectMapper().readTree(server.requestBodies().get(0));
            assertEquals("disabled", body.path("thinking").path("type").asText(),
                    "请求体必须含 thinking=disabled: " + body);
            assertEquals(150, body.path("max_tokens").asInt(), "reason max_tokens 应为 150: " + body);
            String system = body.path("messages").path(0).path("content").asText();
            assertTrue(system.contains("禁止编造"), "reason 提示词应为 v2 压缩版: " + system);
            assertEquals("目标课程相同，推荐加入", resp.reason());
            assertEquals("LLM", resp.reasonSource());
        }
    }
}
