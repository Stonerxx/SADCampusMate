package com.campusmate.ai.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campusmate.ai.enums.AiScene;

import java.time.LocalDateTime;

/**
 * LLM 结果缓存（01-domain-model.md §3.9）：
 * cache_key = sha256(scene + 输入)，TTL 24h（03 §8.3，AI-LAT-2 相同输入复用）；
 * model = "mock" 表示本地 Mock 产出，响应 source 据此标注。
 */
@TableName("ai_cache")
public class AiCache {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String cacheKey;
    private AiScene scene;
    private String outputText;
    private String model;
    private LocalDateTime expiresAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCacheKey() {
        return cacheKey;
    }

    public void setCacheKey(String cacheKey) {
        this.cacheKey = cacheKey;
    }

    public AiScene getScene() {
        return scene;
    }

    public void setScene(AiScene scene) {
        this.scene = scene;
    }

    public String getOutputText() {
        return outputText;
    }

    public void setOutputText(String outputText) {
        this.outputText = outputText;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
