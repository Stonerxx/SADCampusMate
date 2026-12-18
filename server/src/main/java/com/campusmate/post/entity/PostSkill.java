package com.campusmate.post.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.post.enums.PostType;

/**
 * 帖子技能标签（01-domain-model.md §3.10）。多态表，不建外键。
 */
@TableName("post_skill")
public class PostSkill {

    @TableId(type = IdType.AUTO)
    private Long id;

    private PostType postType;
    private Long postId;
    private String skillName;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public PostType getPostType() {
        return postType;
    }

    public void setPostType(PostType postType) {
        this.postType = postType;
    }

    public Long getPostId() {
        return postId;
    }

    public void setPostId(Long postId) {
        this.postId = postId;
    }

    public String getSkillName() {
        return skillName;
    }

    public void setSkillName(String skillName) {
        this.skillName = skillName;
    }
}
