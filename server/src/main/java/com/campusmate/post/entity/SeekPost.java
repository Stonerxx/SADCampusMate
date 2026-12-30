package com.campusmate.post.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.post.enums.SeekPostStatus;

import java.time.LocalDateTime;

/**
 * 个人求组帖（01-domain-model.md §3.5）。
 * target_course_id + time_slots 为必填（D3/BR-26）；状态机见 02-state-machines.md §3。
 */
@TableName("seek_post")
public class SeekPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long authorId;
    private Long targetCourseId;
    private String title;
    private String intro;
    private String expectedRole;

    /** 技能标签，JSON 数组文本（V4 由 post_skill 并入，编解码走 JsonUtil） */
    private String skills;

    private String timeSlots;
    private Boolean acceptInvitation;
    private LocalDateTime expiresAt;
    private SeekPostStatus status;
    private Integer version;
    private LocalDateTime expiryRemindedAt;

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

    public Long getTargetCourseId() {
        return targetCourseId;
    }

    public void setTargetCourseId(Long targetCourseId) {
        this.targetCourseId = targetCourseId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getIntro() {
        return intro;
    }

    public void setIntro(String intro) {
        this.intro = intro;
    }

    public String getExpectedRole() {
        return expectedRole;
    }

    public void setExpectedRole(String expectedRole) {
        this.expectedRole = expectedRole;
    }

    public String getSkills() {
        return skills;
    }

    public void setSkills(String skills) {
        this.skills = skills;
    }

    public String getTimeSlots() {
        return timeSlots;
    }

    public void setTimeSlots(String timeSlots) {
        this.timeSlots = timeSlots;
    }

    public Boolean getAcceptInvitation() {
        return acceptInvitation;
    }

    public void setAcceptInvitation(Boolean acceptInvitation) {
        this.acceptInvitation = acceptInvitation;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public SeekPostStatus getStatus() {
        return status;
    }

    public void setStatus(SeekPostStatus status) {
        this.status = status;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public LocalDateTime getExpiryRemindedAt() {
        return expiryRemindedAt;
    }

    public void setExpiryRemindedAt(LocalDateTime expiryRemindedAt) {
        this.expiryRemindedAt = expiryRemindedAt;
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
