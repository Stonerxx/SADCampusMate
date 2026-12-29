package com.campusmate.buddy;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.buddy.dto.BuddyListQuery;
import com.campusmate.buddy.dto.BuddyPostDTO;
import com.campusmate.buddy.dto.CreateBuddyPostRequest;
import com.campusmate.buddy.entity.BuddyPost;
import com.campusmate.buddy.enums.BuddyCategory;
import com.campusmate.buddy.enums.BuddyPostStatus;
import com.campusmate.buddy.mapper.BuddyPostMapper;
import com.campusmate.common.api.PageResult;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.post.PostAssembler;
import com.campusmate.post.dto.PublicUserDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 校园搭子（MVP，GitHub #17）。
 * 轻量化设计：
 * - 只维护 buddy_post 单表；不建申请/成员/审批表；
 * - 感兴趣的同学通过现有消息中心（message）私信作者，搭子关系线下确认；
 * - 状态机只有 OPEN/CLOSED（作者关闭），不做过期自动流转（02-state-machines.md §6）；
 * - 内容过审复用 ContentSafetyService，联系方式隐私沿用 BR-19。
 */
@Service
public class BuddyPostService {

    private static final Logger log = LoggerFactory.getLogger(BuddyPostService.class);

    private final BuddyPostMapper buddyPostMapper;
    private final PostAssembler assembler;
    private final ContentSafetyService contentSafety;

    public BuddyPostService(BuddyPostMapper buddyPostMapper, PostAssembler assembler,
                            ContentSafetyService contentSafety) {
        this.buddyPostMapper = buddyPostMapper;
        this.assembler = assembler;
        this.contentSafety = contentSafety;
    }

    // ============================== 发布 ==============================

    @Transactional
    public BuddyPostDTO create(long userId, CreateBuddyPostRequest req) {
        contentSafety.check(req.description(), "description");
        contentSafety.check(req.place(), "place");
        if (req.meetTime() != null && !req.meetTime().isAfter(LocalDateTime.now())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "约定时间必须晚于当前时间");
        }

        BuddyPost post = new BuddyPost();
        post.setAuthorId(userId);
        post.setCategory(req.category());
        post.setDescription(req.description().trim());
        post.setPlace(trimToNull(req.place()));
        post.setMeetTime(req.meetTime());
        post.setCapacity(req.capacity());
        post.setStatus(BuddyPostStatus.OPEN);
        buddyPostMapper.insert(post);

        log.info("发布搭子帖 id={} author={} category={}", post.getId(), userId, req.category());
        return toDTO(post, assembler.user(userId), true);
    }

    // ============================== 列表 ==============================

    public PageResult<BuddyPostDTO> list(BuddyListQuery q, Long viewerId) {
        BuddyPostStatus status = parseStatus(q.status());
        LambdaQueryWrapper<BuddyPost> qw = new LambdaQueryWrapper<BuddyPost>()
                .eq(BuddyPost::getStatus, status);
        if (StringUtils.hasText(q.category())) {
            qw.eq(BuddyPost::getCategory, parseCategory(q.category()));
        }
        if (StringUtils.hasText(q.q())) {
            String keyword = q.q().trim();
            qw.and(w -> w.like(BuddyPost::getDescription, keyword)
                    .or().like(BuddyPost::getPlace, keyword));
        }
        qw.orderByDesc(BuddyPost::getCreatedAt).orderByDesc(BuddyPost::getId);

        Page<BuddyPost> page = buddyPostMapper.selectPage(new Page<>(q.page(), q.size()), qw);
        List<BuddyPostDTO> items = new ArrayList<>();
        if (!page.getRecords().isEmpty()) {
            Map<Long, PublicUserDTO> authors = assembler.users(
                    page.getRecords().stream().map(BuddyPost::getAuthorId).distinct().toList());
            for (BuddyPost p : page.getRecords()) {
                items.add(toDTO(p, authors.get(p.getAuthorId()),
                        viewerId != null && viewerId.equals(p.getAuthorId())));
            }
        }
        return PageResult.of(page, items);
    }

    // ============================== 详情 ==============================

    public BuddyPostDTO detail(long id, Long viewerId) {
        BuddyPost post = requirePost(id);
        return toDTO(post, assembler.user(post.getAuthorId()),
                viewerId != null && viewerId.equals(post.getAuthorId()));
    }

    // ============================== 关闭 ==============================

    /**
     * 仅作者；OPEN → CLOSED（幂等：已 CLOSED 直接返回详情）。
     * MVP 用 updateById：并发双关结果相同（同值覆盖），不值得为搭子帖上乐观锁。
     */
    @Transactional
    public BuddyPostDTO close(long userId, long id) {
        BuddyPost post = requirePost(id);
        if (!post.getAuthorId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有作者可以关闭搭子帖");
        }
        if (post.getStatus() == BuddyPostStatus.OPEN) {
            post.setStatus(BuddyPostStatus.CLOSED);
            buddyPostMapper.updateById(post);
        }
        return toDTO(post, assembler.user(post.getAuthorId()), true);
    }

    // ============================== 内部工具 ==============================

    private BuddyPost requirePost(long id) {
        BuddyPost post = buddyPostMapper.selectById(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "搭子帖不存在");
        }
        return post;
    }

    private BuddyPostDTO toDTO(BuddyPost post, PublicUserDTO author, boolean isAuthor) {
        return new BuddyPostDTO(post.getId(), author, post.getCategory(), post.getDescription(),
                post.getPlace(), post.getMeetTime(), post.getCapacity(), post.getStatus().name(),
                isAuthor, post.getCreatedAt());
    }

    private BuddyPostStatus parseStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return BuddyPostStatus.OPEN;
        }
        try {
            return BuddyPostStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "status 参数不正确");
        }
    }

    private BuddyCategory parseCategory(String category) {
        try {
            return BuddyCategory.valueOf(category.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "category 参数不正确");
        }
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
