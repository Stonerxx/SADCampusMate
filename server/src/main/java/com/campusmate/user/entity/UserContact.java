package com.campusmate.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 联系方式与逐项可见开关（1:1，主键即 user_id）。
 * 安全约定（SEC-3）：列表/详情接口不得直接返回本表，只有 ContactService 能读。
 * 本实体只服务于「本人读自己的联系方式」（GET/PUT /me/contact）。
 */
@TableName("user_contact")
public class UserContact {

    @TableId(type = IdType.INPUT)
    private Long userId;

    private String phone;
    private String qq;
    private Boolean phoneVisible;
    private Boolean qqVisible;
    private LocalDateTime updatedAt;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getQq() {
        return qq;
    }

    public void setQq(String qq) {
        this.qq = qq;
    }

    public Boolean getPhoneVisible() {
        return phoneVisible;
    }

    public void setPhoneVisible(Boolean phoneVisible) {
        this.phoneVisible = phoneVisible;
    }

    public Boolean getQqVisible() {
        return qqVisible;
    }

    public void setQqVisible(Boolean qqVisible) {
        this.qqVisible = qqVisible;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
