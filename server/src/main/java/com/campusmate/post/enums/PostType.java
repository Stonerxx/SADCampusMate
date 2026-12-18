package com.campusmate.post.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 帖子技能标签的多态类型（01-domain-model.md §3.10，post_skill.post_type）。
 */
public enum PostType {
    TEAM, SEEK;

    @EnumValue
    private final String dbValue = name();

    public String getDbValue() {
        return dbValue;
    }
}
