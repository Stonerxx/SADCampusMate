package com.campusmate.buddy;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campusmate.buddy.dto.BuddyListQuery;
import com.campusmate.buddy.dto.CreateBuddyPostRequest;
import com.campusmate.buddy.entity.BuddyPost;
import com.campusmate.buddy.enums.BuddyCategory;
import com.campusmate.buddy.enums.BuddyPostStatus;
import com.campusmate.buddy.mapper.BuddyPostMapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.post.PostAssembler;
import com.campusmate.post.dto.PublicUserDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 校园搭子 MVP（GitHub #17）：发布/列表/关闭权限与幂等/参数校验。
 */
@ExtendWith(MockitoExtension.class)
class BuddyPostServiceTest {

    @Mock
    private BuddyPostMapper buddyPostMapper;
    @Mock
    private PostAssembler assembler;
    @Mock
    private ContentSafetyService contentSafety;

    private BuddyPostService service;

    private static final PublicUserDTO AUTHOR =
            new PublicUserDTO(2L, "小明", null, "2024级", "计算机科学与技术", List.of("Java"));

    @BeforeEach
    void setUp() {
        service = new BuddyPostService(buddyPostMapper, assembler, contentSafety);
    }

    private BuddyPost post(long id, long authorId, BuddyPostStatus status) {
        BuddyPost p = new BuddyPost();
        p.setId(id);
        p.setAuthorId(authorId);
        p.setCategory(BuddyCategory.STUDY);
        p.setDescription("图书馆自习搭子");
        p.setPlace("图书馆三楼");
        p.setStatus(status);
        p.setCreatedAt(LocalDateTime.of(2026, 12, 29, 10, 0));
        return p;
    }

    @Test
    void createInsertsOpenPostAndChecksContent() {
        when(assembler.user(2L)).thenReturn(AUTHOR);
        service.create(2L, new CreateBuddyPostRequest(BuddyCategory.STUDY,
                "图书馆自习搭子", "图书馆三楼",
                LocalDateTime.of(2026, 12, 31, 19, 0), 4));

        verify(contentSafety).check("图书馆自习搭子", "description");
        verify(contentSafety).check("图书馆三楼", "place");
        ArgumentCaptor<BuddyPost> captor = ArgumentCaptor.forClass(BuddyPost.class);
        verify(buddyPostMapper).insert(captor.capture());
        assertEquals(BuddyPostStatus.OPEN, captor.getValue().getStatus());
        assertEquals(BuddyCategory.STUDY, captor.getValue().getCategory());
        assertEquals(2L, captor.getValue().getAuthorId());
    }

    @Test
    void createRejectsPastMeetTime() {
        BizException ex = assertThrows(BizException.class, () ->
                service.create(2L, new CreateBuddyPostRequest(BuddyCategory.MEAL,
                        "一起吃晚饭", null, LocalDateTime.of(2020, 1, 1, 12, 0), null)));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        verify(buddyPostMapper, never()).insert(any(BuddyPost.class));
    }

    @Test
    void listDefaultsToOpenAndFiltersCategory() {
        Page<BuddyPost> page = new Page<>(1, 20);
        page.setRecords(List.of(post(1L, 2L, BuddyPostStatus.OPEN)));
        page.setTotal(1);
        when(buddyPostMapper.selectPage(any(), any())).thenReturn(page);
        when(assembler.users(anyCollection())).thenReturn(java.util.Map.of(2L, AUTHOR));

        var result = service.list(new BuddyListQuery("STUDY", null, null, 1, 20), 2L);
        assertEquals(1, result.total());
        assertTrue(result.items().get(0).isAuthor());
        verify(assembler).users(anyCollection());
    }

    @Test
    void listRejectsInvalidCategory() {
        BizException ex = assertThrows(BizException.class, () ->
                service.list(new BuddyListQuery("NOT_A_CATEGORY", null, null, 1, 20), null));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
    }

    @Test
    void closeRequiresAuthor() {
        when(buddyPostMapper.selectById(1L)).thenReturn(post(1L, 99L, BuddyPostStatus.OPEN));
        BizException ex = assertThrows(BizException.class, () -> service.close(2L, 1L));
        assertEquals(ErrorCode.FORBIDDEN, ex.getCode());
        verify(buddyPostMapper, never()).updateById(any(BuddyPost.class));
    }

    @Test
    void closeTransitionsOpenToClosed() {
        when(buddyPostMapper.selectById(1L)).thenReturn(post(1L, 2L, BuddyPostStatus.OPEN));
        when(buddyPostMapper.updateById(any(BuddyPost.class))).thenReturn(1);
        when(assembler.user(2L)).thenReturn(AUTHOR);

        var dto = service.close(2L, 1L);
        assertEquals("CLOSED", dto.status());
        verify(buddyPostMapper).updateById(any(BuddyPost.class));
    }

    @Test
    void closeIsIdempotent() {
        when(buddyPostMapper.selectById(1L)).thenReturn(post(1L, 2L, BuddyPostStatus.CLOSED));
        when(assembler.user(2L)).thenReturn(AUTHOR);

        var dto = service.close(2L, 1L);
        assertEquals("CLOSED", dto.status());
        verify(buddyPostMapper, never()).updateById(any(BuddyPost.class));
    }

    @Test
    void detailNotFound() {
        when(buddyPostMapper.selectById(404L)).thenReturn(null);
        BizException ex = assertThrows(BizException.class, () -> service.detail(404L, null));
        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
    }
}
