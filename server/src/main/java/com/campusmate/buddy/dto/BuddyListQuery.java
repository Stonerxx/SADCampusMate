package com.campusmate.buddy.dto;

/**
 * 搭子列表查询参数。status 默认 OPEN；q 匹配 description/place。
 */
public record BuddyListQuery(
        String category,
        String status,
        String q,
        long page,
        long size) {
}
