package com.campusmate.common.api;

import com.baomidou.mybatisplus.core.metadata.IPage;

import java.util.List;

/**
 * 分页响应（03-api-permissions-events.md §1）：
 * { items, page, size, total, hasNext }；page 从 1 起，size 默认 20 最大 50。
 */
public record PageResult<T>(List<T> items, long page, long size, long total, boolean hasNext) {

    public static <T> PageResult<T> of(IPage<T> p) {
        return new PageResult<>(p.getRecords(), p.getCurrent(), p.getSize(), p.getTotal(),
                p.getCurrent() * p.getSize() < p.getTotal());
    }

    public static <T> PageResult<T> of(IPage<?> p, List<T> items) {
        return new PageResult<>(items, p.getCurrent(), p.getSize(), p.getTotal(),
                p.getCurrent() * p.getSize() < p.getTotal());
    }
}
