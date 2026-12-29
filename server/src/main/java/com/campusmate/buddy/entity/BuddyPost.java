package com.campusmate.buddy.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.buddy.enums.BuddyCategory;
import com.campusmate.buddy.enums.BuddyPostStatus;

import java.time.LocalDateTime;

/**
 * 校园搭子帖（MVP，GitHub #17，01-domain-model.md §3.12）。
 * 轻量化：单表；感兴趣者经 message 联系作者，不建申请/成员表。
 */
@TableName("buddy_post")
public class BuddyPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long authorId;
    private BuddyCategory category;
    private String description;
    private String place;
    private LocalDateTime meetTime;
    private Integer capacity;
    private BuddyPostStatus status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public void setAuthorId(Long authorId) {
        this.authorId = authorId;
    }

    public BuddyCategory getCategory() {
        return category;
    }

    public void setCategory(BuddyCategory category) {
        this.category = category;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPlace() {
        return place;
    }

    public void setPlace(String place) {
        this.place = place;
    }

    public LocalDateTime getMeetTime() {
        return meetTime;
    }

    public void setMeetTime(LocalDateTime meetTime) {
        this.meetTime = meetTime;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public BuddyPostStatus getStatus() {
        return status;
    }

    public void setStatus(BuddyPostStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
