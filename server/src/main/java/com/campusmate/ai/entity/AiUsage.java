package com.campusmate.ai.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.ai.enums.AiScene;
import com.campusmate.ai.enums.AiUsageStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * LLM 调用计量（01-domain-model.md §3.9）：只追加，按用户按天统计做限流。
 * tokens/cost 预留（课程项目不核算成本，AI-LAT-2 预算由每日限额兜底）。
 */
@TableName("ai_usage")
public class AiUsage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private AiScene scene;
    private AiUsageStatus status;
    private Integer tokens;
    private BigDecimal cost;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public AiScene getScene() {
        return scene;
    }

    public void setScene(AiScene scene) {
        this.scene = scene;
    }

    public AiUsageStatus getStatus() {
        return status;
    }

    public void setStatus(AiUsageStatus status) {
        this.status = status;
    }

    public Integer getTokens() {
        return tokens;
    }

    public void setTokens(Integer tokens) {
        this.tokens = tokens;
    }

    public BigDecimal getCost() {
        return cost;
    }

    public void setCost(BigDecimal cost) {
        this.cost = cost;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
