package com.campusmate.post.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.post.enums.TeamPostStatus;

import java.time.LocalDateTime;

/**
 * 团队招募帖（01-domain-model.md §3.4）。
 * - time_slots 存 JSON 文本，编解码走 JsonUtil；
 * - member_count 含发起者，从 1 开始（D4）；
 * - 状态转换见 02-state-machines.md §2，写路径用「条件更新 + FOR UPDATE」实现幂等。
 */
@TableName("team_post")
public class TeamPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long authorId;
    private Long courseId;
    private String title;
    private String description;
    private Integer capacity;
    private Integer memberCount;
    private String roleRequirements;

    /** 技能标签，JSON 数组文本（V4 由 post_skill 并入，编解码走 JsonUtil） */
    private String skills;

    private String timeSlots;
    private String location;
    private LocalDateTime deadline;
    private LocalDateTime expiresAt;
    private TeamPostStatus status;
    private Integer version;
    private LocalDateTime expiryRemindedAt;
    private LocalDateTime closedAt;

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

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public Integer getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(Integer memberCount) {
        this.memberCount = memberCount;
    }

    public String getRoleRequirements() {
        return roleRequirements;
    }

    public void setRoleRequirements(String roleRequirements) {
        this.roleRequirements = roleRequirements;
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

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public LocalDateTime getDeadline() {
        return deadline;
    }

    public void setDeadline(LocalDateTime deadline) {
        this.deadline = deadline;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public TeamPostStatus getStatus() {
        return status;
    }

    public void setStatus(TeamPostStatus status) {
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

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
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
