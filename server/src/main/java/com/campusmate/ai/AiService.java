package com.campusmate.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.ai.dto.MatchReasonRequest;
import com.campusmate.ai.dto.MatchReasonResponse;
import com.campusmate.ai.dto.PolishRequest;
import com.campusmate.ai.dto.PolishResponse;
import com.campusmate.ai.entity.AiCache;
import com.campusmate.ai.entity.AiUsage;
import com.campusmate.ai.enums.AiScene;
import com.campusmate.ai.enums.AiUsageStatus;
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
import com.campusmate.post.entity.SeekPost;
import com.campusmate.post.entity.TeamPost;
import com.campusmate.post.mapper.SeekPostMapper;
import com.campusmate.post.mapper.TeamPostMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * AI 辅助（UC-16/17，03-api-permissions-events.md §2.4/2.6/8.3，SRS §7.6）：
 * - 零自主写操作：只产出建议文案，不发布/不修改/不联系（AI-AUT）；发布权始终在人（BR-10）；
 * - 每日配额：POLISH 10 次、MATCH_REASON 30 次（按用户按天，ai_usage 计数 + GET_LOCK 命名锁防并发超发）；
 * - 缓存：key=sha256(scene+输入)，TTL 24h，缓存命中不计量（AI-LAT-2）；
 * - 降级：推荐理由 LLM 失败→模板文案；润色无模板可降→503（AI-LAT-3）；
 * - 隐私：只发送用户草稿与匿名化匹配事实，绝不发送手机号/QQ/真实姓名/openid（AI-PRI-1）；
 *   提示词固定模板（AI-PRI-2），日志不含内容（AI-PRI-3）。
 *
 * 注意：GET_LOCK 与连接绑定，调用入口必须 @Transactional（含 polishSeekPost → polish 的自调用链）。
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    /** 推荐理由 ≤80 字（03 §8.3） */
    static final int REASON_MAX_CHARS = 80;
    /** 润色输出上限（输入 ≤500） */
    static final int POLISH_MAX_CHARS = 1000;
    /** 缓存 TTL（03 §8.3） */
    static final Duration CACHE_TTL = Duration.ofHours(24);

    /** 提示词固定模板（AI-PRI-2） */
    static final String MATCH_REASON_SYSTEM = "你是校园组队平台的文案助手。根据给定的匹配事实写一句推荐理由。"
            + "要求：只使用给定的事实，不得新增任何事实；不得承诺或评价；"
            + "输出一句话，不超过 80 个汉字；直接输出理由，不要任何前缀或解释。";
    static final String POLISH_SYSTEM = "你是校园组队平台 CampusMate 的文案助手。请把用户的草稿润色成一段方便同学快速判断是否适合组队的自我介绍。\n"
            + "1. 按“求组意向与期望分工 → 技能与实践经历 → 可投入时间”的顺序组织内容。把分散在各处的同类信息合并，未提及的内容直接跳过。\n"
            + "2. 修正错别字、语病和标点，删去重复、空话和无关铺垫。冗长草稿尽量精简到原文的 60%～80%，简短草稿无需强行压缩，保留有效信息优先。\n"
            + "3. 使用第一人称，语气自然、真诚、友好，像学生向同学介绍自己，避免公文腔和营销用语。\n"
            + "4. 保持原意和能力程度，保留技术术语、数字、时间限制和不确定性。区分做过的事和愿意承担的任务，不夸大能力，不添加原文没有的事实。\n"
            + "5. 逐字保留原文中所有【已隐藏联系方式N】格式的占位符，编号和出现次数必须一致。不得新增联系方式或占位符。\n"
            + "只输出润色后的正文，不加标题、列表、前缀或解释。";

    private final AppProperties props;
    private final TeamPostService teamPostService;
    private final SeekPostService seekPostService;
    private final TeamPostMapper teamPostMapper;
    private final SeekPostMapper seekPostMapper;
    private final CourseMapper courseMapper;
    private final AiCacheMapper aiCacheMapper;
    private final AiUsageMapper aiUsageMapper;
    private final JsonUtil json;
    private final LlmClient llm;
    private final TransactionTemplate txTemplate;

    public AiService(AppProperties props, ObjectMapper objectMapper, PlatformTransactionManager txManager,
                     TeamPostService teamPostService, SeekPostService seekPostService,
                     TeamPostMapper teamPostMapper, SeekPostMapper seekPostMapper, CourseMapper courseMapper,
                     AiCacheMapper aiCacheMapper, AiUsageMapper aiUsageMapper, JsonUtil json) {
        this.props = props;
        this.teamPostService = teamPostService;
        this.seekPostService = seekPostService;
        this.teamPostMapper = teamPostMapper;
        this.seekPostMapper = seekPostMapper;
        this.courseMapper = courseMapper;
        this.aiCacheMapper = aiCacheMapper;
        this.aiUsageMapper = aiUsageMapper;
        this.json = json;
        this.llm = props.ai().mock() ? new MockLlmClient() : new RealLlmClient(props.ai(), objectMapper);
        // 计量行独立事务：即使主流程回滚（如润色 503），失败计量也不丢
        TransactionTemplate template = new TransactionTemplate(txManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.txTemplate = template;
    }

    // ============================== 润色（UC-16） ==============================

    /** 通用润色（03 §2.6）：/ai/polish。 */
    @Transactional
    public PolishResponse polish(long userId, PolishRequest req) {
        // 隐私（AI-PRI-1，2026-12-21 修正）：发送前对联系方式打码；缓存 key/内容均为打码版
        // （不同用户的相同草稿共享缓存），输出按请求方自己的原文恢复联系方式。
        String masked = maskContacts(req.text());
        // 提示词更新后重新生成，离线清理稿与模型建议分别缓存。
        String key = cacheKey(AiScene.POLISH, POLISH_SYSTEM + "\n" + llm.model() + "\n" + masked);
        // 缓存先于配额：缓存复用零成本，不占每日限额（AI-LAT-2）
        AiCache hit = findCache(key);
        if (hit != null) {
            return new PolishResponse(restoreAndTruncate(hit.getOutputText(), req.text()), sourceOf(hit.getModel()));
        }
        String lock = quotaLock(userId, AiScene.POLISH, props.ai().polishDailyLimit());
        try {
            String suggestion;
            try {
                suggestion = cleanDraft(llm.complete(AiScene.POLISH, POLISH_SYSTEM, masked));
                if (!contactPlaceholders(masked).equals(contactPlaceholders(suggestion))) {
                    throw new LlmUnavailableException("联系方式占位符不完整或已被修改");
                }
            } catch (LlmUnavailableException e) {
                log.warn("AI 润色不可用，返回 503 scene=POLISH cause={}", e.getMessage());
                recordUsage(userId, AiScene.POLISH, AiUsageStatus.FAILED, 0);
                throw new BizException(ErrorCode.LLM_UNAVAILABLE);
            }
            recordUsage(userId, AiScene.POLISH, AiUsageStatus.USED, 0);
            saveCache(key, AiScene.POLISH, suggestion);
            return new PolishResponse(restoreAndTruncate(suggestion, req.text()), sourceOf(llm.model()));
        } finally {
            aiUsageMapper.releaseLock(lock);
        }
    }

    /** 求组帖编辑页润色（03 §2.4）：仅作者；建议不写入，用户确认后自行发布（AI-AUT）。 */
    @Transactional
    public PolishResponse polishSeekPost(long userId, long seekPostId, PolishRequest req) {
        seekPostService.requireAuthor(seekPostId, userId);
        return polish(userId, req);
    }

    // ============================== 推荐理由（UC-17） ==============================

    /** 推荐理由（03 §2.6）：与详情页同口径计算事实，LLM 只做转写。 */
    @Transactional
    public MatchReasonResponse matchReason(long userId, MatchReasonRequest req) {
        MatchDTO match = teamPostService.viewerMatch(userId, req.teamPostId(), req.seekPostId());
        List<MatchFactDTO> positives = match.facts().stream()
                .filter(f -> f.weight() > 0)
                .toList();
        if (positives.isEmpty()) {
            // 没有正向事实，不调 LLM，直接模板（03 §8.3）
            return new MatchReasonResponse(match.reason(), "TEMPLATE");
        }

        TeamPost post = teamPostMapper.selectById(req.teamPostId());
        Course course = courseMapper.selectById(post.getCourseId());
        String courseName = course == null ? null : course.getName();
        String expectedRole = null;
        if (req.seekPostId() != null) {
            SeekPost seek = seekPostMapper.selectById(req.seekPostId());
            expectedRole = seek == null ? null : seek.getExpectedRole();
        }

        // 缓存输入 = 事实 + 课程/角色名；帖子/资料变更 → facts 变化 → 自然换 key（03 §8.3）
        String cacheInput = json.write(match.facts()) + "|" + courseName + "|"
                + post.getRoleRequirements() + "|" + expectedRole;
        String key = cacheKey(AiScene.MATCH_REASON, cacheInput);
        String prompt = matchReasonPrompt(courseName, post.getRoleRequirements(), expectedRole, positives);

        // 缓存先于配额：缓存复用零成本，不占每日限额（AI-LAT-2）
        AiCache hit = findCache(key);
        if (hit != null) {
            return new MatchReasonResponse(hit.getOutputText(), reasonSourceOf(hit.getModel()));
        }
        String lock = quotaLock(userId, AiScene.MATCH_REASON, props.ai().matchReasonDailyLimit());
        try {
            String reason;
            try {
                reason = cleanReason(llm.complete(AiScene.MATCH_REASON, MATCH_REASON_SYSTEM, prompt));
            } catch (LlmUnavailableException e) {
                log.warn("LLM 推荐理由不可用，降级模板 scene=MATCH_REASON cause={}", e.getMessage());
                recordUsage(userId, AiScene.MATCH_REASON, AiUsageStatus.FAILED, 0);
                return new MatchReasonResponse(match.reason(), "TEMPLATE");
            }
            recordUsage(userId, AiScene.MATCH_REASON, AiUsageStatus.USED, 0);
            saveCache(key, AiScene.MATCH_REASON, reason);
            return new MatchReasonResponse(reason, reasonSourceOf(llm.model()));
        } finally {
            aiUsageMapper.releaseLock(lock);
        }
    }

    // ============================== 配额（ai_usage 按用户按天计数） ==============================

    /**
     * 获取命名锁并检查当日用量；未超限则返回锁名（调用方 finally 释放）。
     * GET_LOCK 与连接绑定 → 调用方法必须 @Transactional（获取/释放同一连接，02 §8）。
     */
    private String quotaLock(long userId, AiScene scene, int dailyLimit) {
        String lockName = "campusmate:ai:" + userId + ":" + scene.getDbValue();
        Integer locked = aiUsageMapper.getLock(lockName, 5);
        if (locked == null || locked != 1) {
            throw new BizException(ErrorCode.RATE_LIMITED, "AI 服务繁忙，请稍后再试");
        }
        long used = aiUsageMapper.selectCount(new LambdaQueryWrapper<AiUsage>()
                .eq(AiUsage::getUserId, userId)
                .eq(AiUsage::getScene, scene)
                .ge(AiUsage::getCreatedAt, LocalDate.now().atStartOfDay()));
        if (used >= dailyLimit) {
            aiUsageMapper.releaseLock(lockName);
            throw new BizException(ErrorCode.RATE_LIMITED, quotaMessage(scene));
        }
        return lockName;
    }

    private static String quotaMessage(AiScene scene) {
        return switch (scene) {
            case POLISH -> "今日 AI 润色次数已用完，明天再来吧";
            case MATCH_REASON -> "今日 AI 推荐理由次数已用完，明天再来吧";
        };
    }

    /** 计量行独立事务提交：主流程回滚不丢计量（成本可追溯）。tokens/cost 预留，暂记 0。 */
    private void recordUsage(long userId, AiScene scene, AiUsageStatus status, int tokens) {
        txTemplate.executeWithoutResult(tx -> {
            AiUsage usage = new AiUsage();
            usage.setUserId(userId);
            usage.setScene(scene);
            usage.setStatus(status);
            usage.setTokens(tokens);
            usage.setCost(BigDecimal.ZERO);
            aiUsageMapper.insert(usage);
        });
    }

    // ============================== 缓存（ai_cache，TTL 24h） ==============================

    private AiCache findCache(String key) {
        return aiCacheMapper.selectOne(new LambdaQueryWrapper<AiCache>()
                .eq(AiCache::getCacheKey, key)
                .ge(AiCache::getExpiresAt, LocalDateTime.now()));
    }

    private void saveCache(String key, AiScene scene, String output) {
        AiCache cache = new AiCache();
        cache.setCacheKey(key);
        cache.setScene(scene);
        cache.setOutputText(output);
        cache.setModel(llm.model());
        cache.setExpiresAt(LocalDateTime.now().plus(CACHE_TTL));
        try {
            aiCacheMapper.insert(cache);
        } catch (DuplicateKeyException e) {
            // 并发同 key 写入：内容等价，忽略（uk_ai_cache_key 兜底）
            log.debug("ai_cache 并发写入，忽略（内容等价）key={}", key);
        }
    }

    // ============================== 文案工具（包内可见，供测试与 MockLlmClient 复用） ==============================

    /** 联系方式识别模式（AI-PRI-1）：邮箱 / 手机号 / QQ / 微信。
     *  邮箱优先匹配，避免邮箱本地部分里的手机号/QQ/微信先被截走、只留下部分邮箱。
     *  手机号覆盖分隔符写法（138-1234-5678 / 138 1234 5678）；微信标签覆盖微信/威信/weixin/wechat/wx/vx（英文不区分大小写）。
     *  宁多打码（误伤代价=联系方式被隐藏，安全侧）勿漏打码（漏掉=原文外发）。 */
    static final List<Pattern> CONTACT_PATTERNS = List.of(
            Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}"),
            Pattern.compile("1[3-9](?:[\\s-]?\\d){9}"),
            Pattern.compile("[qQ]{2}\\s*[:：]?\\s*\\d{5,}"),
            Pattern.compile("(?i)(?:微信|威信|weixin|wechat)\\s*[:：]?\\s*[a-zA-Z0-9_-]{4,}"),
            // wx/vx 标签短、易误伤英文，用词边界约束（前一个字符不能是字母/数字/下划线）
            Pattern.compile("(?i)(?<![a-zA-Z0-9_])(?:wx|vx)\\s*[:：]?\\s*[a-zA-Z0-9_-]{4,}")
    );
    static final String MASK_PREFIX = "【已隐藏联系方式";
    private static final Pattern CONTACT_PLACEHOLDER = Pattern.compile(MASK_PREFIX + "(\\d+)】");

    private static List<String> contactPlaceholders(String text) {
        return CONTACT_PLACEHOLDER.matcher(text).results().map(match -> match.group()).sorted().toList();
    }

    /** 联系方式在原文中的位置与内容（mask 与 restore 共用的同一套序号口径）。 */
    private record ContactSpan(int start, int end, String text) {
    }

    /**
     * 按模式顺序扫描原文、按出现位置排序收集联系方式。
     * 重叠不重复计数：宽匹配（如"微信 wx_abc123"）先接受，被它覆盖的子串（"wx_abc123"）跳过——
     * 保证 mask 与 restore 的占位序号一致。
     */
    static List<ContactSpan> collectContactSpans(String text) {
        List<ContactSpan> spans = new ArrayList<>();
        if (text == null) {
            return spans;
        }
        for (Pattern p : CONTACT_PATTERNS) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                boolean overlaps = false;
                for (ContactSpan s : spans) {
                    if (m.start() < s.end() && m.end() > s.start()) {
                        overlaps = true;
                        break;
                    }
                }
                if (!overlaps) {
                    spans.add(new ContactSpan(m.start(), m.end(), m.group()));
                }
            }
        }
        spans.sort((a, b) -> Integer.compare(a.start(), b.start()));
        return spans;
    }

    /** 发送 LLM 前打码：每个联系方式替换为序号占位（【已隐藏联系方式N】），序号与 collectContactSpans 一致。 */
    static String maskContacts(String text) {
        List<ContactSpan> spans = collectContactSpans(text);
        if (spans.isEmpty()) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        for (int i = 0; i < spans.size(); i++) {
            ContactSpan s = spans.get(i);
            sb.append(text, pos, s.start());
            sb.append(MASK_PREFIX).append(i + 1).append("】");
            pos = s.end();
        }
        sb.append(text, pos, text.length());
        return sb.toString();
    }

    /** 按请求方自己的原文恢复占位（缓存共享打码版，恢复只发生在本地，LLM 永不见原文联系方式）。 */
    static String restoreContacts(String maskedOutput, String original) {
        if (maskedOutput == null || original == null) {
            return maskedOutput;
        }
        List<ContactSpan> contacts = collectContactSpans(original);
        Matcher m = CONTACT_PLACEHOLDER.matcher(maskedOutput);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int idx = Integer.parseInt(m.group(1)) - 1;
            String replacement = idx >= 0 && idx < contacts.size() ? contacts.get(idx).text() : m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * 恢复联系方式后统一截断到上限。恢复可能让文本变长（原文联系方式比占位符长），
     * 若截断点恰好落在联系方式中间，则回退到该联系方式之前——不把手机号/微信截成半截。
     */
    private static String restoreAndTruncate(String maskedOutput, String original) {
        return truncateKeepingContacts(restoreContacts(maskedOutput, original), POLISH_MAX_CHARS);
    }

    /** 截断到上限；截断点落在联系方式中间时回退到该联系方式之前（反复回退直到稳定）。 */
    static String truncateKeepingContacts(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        int cut = max;
        boolean moved;
        do {
            moved = false;
            for (Pattern p : CONTACT_PATTERNS) {
                Matcher m = p.matcher(text);
                while (m.find()) {
                    if (m.start() < cut && m.end() > cut) {
                        cut = m.start();
                        moved = true;
                    }
                }
            }
        } while (moved);
        return text.substring(0, cut);
    }

    /** 缓存 key：sha256(scene + 输入)，64 位 hex（03 §8.3）。 */
    static String cacheKey(AiScene scene, String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((scene.getDbValue() + "\n" + input).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 润色输出清理：去首尾空白、尾部标点。
     *  截断不在这一步做：恢复联系方式后再统一截断（{@link #restoreAndTruncate}），
     *  否则恢复会让长度越过上限，且可能在截断点切出半截联系方式。 */
    static String cleanDraft(String text) {
        String s = text == null ? "" : text.trim();
        return s.replaceAll("[，。！？!?\\s]+$", "");
    }

    /** 推荐理由清理：去首尾空白、成对引号，截断到 80 字（03 §8.3）。 */
    static String cleanReason(String text) {
        String s = text == null ? "" : text.trim();
        if (s.length() >= 2
                && ((s.startsWith("“") && s.endsWith("”")) || (s.startsWith("\"") && s.endsWith("\"")))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return truncate(s, REASON_MAX_CHARS);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 推荐理由提示词输入：仅 facts + 课程名/角色名（03 §8.3，AI-PRI-1）。 */
    static String matchReasonPrompt(String courseName, String roleRequirements, String expectedRole,
                                    List<MatchFactDTO> positives) {
        StringBuilder sb = new StringBuilder();
        sb.append("课程：").append(StringUtils.hasText(courseName) ? courseName : "未填写").append('\n');
        sb.append("角色需求：").append(StringUtils.hasText(roleRequirements) ? roleRequirements : "未填写").append('\n');
        sb.append("期望角色：").append(StringUtils.hasText(expectedRole) ? expectedRole : "未填写").append('\n');
        sb.append("匹配事实：");
        sb.append(positives.stream().map(MatchFactDTO::detail).collect(Collectors.joining("；")));
        return sb.toString();
    }

    private static String sourceOf(String model) {
        return "mock".equals(model) ? "MOCK" : "LLM";
    }

    private static String reasonSourceOf(String model) {
        return "mock".equals(model) ? "TEMPLATE" : "LLM";
    }
}
