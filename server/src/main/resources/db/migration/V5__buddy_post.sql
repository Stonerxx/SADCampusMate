-- =====================================================================
-- CampusMate V5：校园搭子（GitHub #17，MVP）
-- 轻量化设计：只新增 1 张表；不建申请/成员/审批表，
-- 感兴趣的同学通过现有消息中心（message）联系作者，搭子关系线下确认。
-- =====================================================================

CREATE TABLE `buddy_post` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `author_id`   BIGINT       NOT NULL COMMENT '发起人',
    `category`    VARCHAR(16)  NOT NULL COMMENT 'MEAL/STUDY/SPORT/RIDE/SHOPPING/OTHER',
    `description` VARCHAR(500) NOT NULL COMMENT '搭子内容说明（不含联系方式，BR-19）',
    `place`       VARCHAR(128) NULL COMMENT '集合地点',
    `meet_time`   DATETIME(3)  NULL COMMENT '约定时间',
    `capacity`    TINYINT      NULL COMMENT '人数上限，NULL=不限',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
    `created_at`  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_buddy_status_created` (`status`, `created_at`),
    KEY `idx_buddy_author` (`author_id`, `status`),
    CONSTRAINT `fk_buddy_author` FOREIGN KEY (`author_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '校园搭子帖';
