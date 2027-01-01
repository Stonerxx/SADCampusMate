-- 授权独立于可移除的消息。作者由帖子确定，不复制手机号或 QQ。
CREATE TABLE buddy_contact_exchange (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    requester_id BIGINT NOT NULL,
    channel VARCHAR(8) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    active_flag TINYINT GENERATED ALWAYS AS
        (CASE WHEN status IN ('PENDING','ACCEPTED') THEN 1 ELSE NULL END) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_buddy_active (post_id, requester_id, active_flag),
    KEY idx_buddy_requester (requester_id, status),
    FOREIGN KEY (post_id) REFERENCES buddy_post(id),
    FOREIGN KEY (requester_id) REFERENCES `user`(id),
    CHECK (channel IN ('PHONE','QQ')),
    CHECK (status IN ('PENDING','ACCEPTED','REJECTED','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
