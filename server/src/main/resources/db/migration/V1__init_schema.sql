-- =====================================================================
-- CampusMate V1：全部表 + 索引
-- 对照：docs/design/01-domain-model.md（P0 已冻结，2026-12-13）
-- MySQL 8.0 / InnoDB / utf8mb4 / DATETIME(3)；迁移只增不改
-- =====================================================================

-- 1. 用户
CREATE TABLE `user` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `openid`        VARCHAR(64)  NOT NULL COMMENT '微信openid，不对外下发（SEC-1）',
    `unionid`       VARCHAR(64)  NULL COMMENT '预留',
    `role`          VARCHAR(16)  NOT NULL DEFAULT 'STUDENT' COMMENT 'STUDENT/ADMIN',
    `nickname`      VARCHAR(32)  NOT NULL COMMENT '默认 微信用户xxxx，可改',
    `avatar_url`    VARCHAR(512) NULL,
    `grade`         VARCHAR(16)  NULL COMMENT '如 2024级/大二',
    `major`         VARCHAR(64)  NULL COMMENT '专业',
    `status`        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    `last_login_at` DATETIME(3)  NULL,
    `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_openid` (`openid`),
    KEY `idx_user_role` (`role`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户';

-- 2. 个人技能标签
CREATE TABLE `user_skill` (
    `id`         BIGINT      NOT NULL AUTO_INCREMENT,
    `user_id`    BIGINT      NOT NULL,
    `skill_name` VARCHAR(32) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_skill` (`user_id`, `skill_name`),
    CONSTRAINT `fk_user_skill_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '个人技能标签';

-- 3. 联系方式与逐项可见开关（1:1；唯一读取方是 ContactService，SEC-3）
CREATE TABLE `user_contact` (
    `user_id`       BIGINT      NOT NULL,
    `phone`         VARCHAR(20) NULL,
    `qq`            VARCHAR(20) NULL,
    `phone_visible` TINYINT(1)  NOT NULL DEFAULT 0,
    `qq_visible`    TINYINT(1)  NOT NULL DEFAULT 0,
    `updated_at`    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`user_id`),
    CONSTRAINT `fk_user_contact_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '联系方式与可见开关';

-- 4. 会话（刷新令牌；SHA-256 存储，使用即轮换）
CREATE TABLE `user_session` (
    `id`                 BIGINT      NOT NULL AUTO_INCREMENT,
    `user_id`            BIGINT      NOT NULL,
    `refresh_token_hash` CHAR(64)    NOT NULL,
    `expires_at`         DATETIME(3) NOT NULL,
    `revoked_at`         DATETIME(3) NULL,
    `created_at`         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_session_token` (`refresh_token_hash`),
    KEY `idx_user_session_user` (`user_id`),
    CONSTRAINT `fk_user_session_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '刷新令牌会话';

-- 5. 标准课程目录（BR-21：code+学年+学期 唯一）
CREATE TABLE `course` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `code`          VARCHAR(32)  NOT NULL COMMENT '课程代码',
    `name`          VARCHAR(128) NOT NULL COMMENT '课程名称',
    `academic_year` VARCHAR(16)  NOT NULL COMMENT '如 2026-2027',
    `term`          VARCHAR(8)   NOT NULL COMMENT '1/2',
    `target_grade`  VARCHAR(32)  NULL COMMENT '目标年级',
    `target_major`  VARCHAR(64)  NULL COMMENT '目标专业',
    `teacher`       VARCHAR(64)  NULL,
    `campus`        VARCHAR(64)  NULL,
    `is_active`     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '目录是否可选',
    `created_by`    BIGINT       NULL COMMENT '导入管理员',
    `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_course_code_term` (`code`, `academic_year`, `term`),
    CONSTRAINT `fk_course_creator` FOREIGN KEY (`created_by`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '标准课程目录';

-- 6. CSV 导入记录（BR-22：file_hash 幂等）
CREATE TABLE `course_import` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `admin_id`      BIGINT       NULL,
    `file_name`     VARCHAR(255) NOT NULL,
    `file_hash`     CHAR(64)     NOT NULL,
    `total_rows`    INT          NOT NULL DEFAULT 0,
    `inserted_rows` INT          NOT NULL DEFAULT 0,
    `skipped_rows`  INT          NOT NULL DEFAULT 0,
    `error_rows`    INT          NOT NULL DEFAULT 0,
    `error_detail`  JSON         NULL,
    `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_course_import_hash` (`file_hash`),
    CONSTRAINT `fk_course_import_admin` FOREIGN KEY (`admin_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '课程 CSV 导入记录';

-- 7. 团队招募帖
CREATE TABLE `team_post` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT,
    `author_id`          BIGINT       NOT NULL,
    `course_id`          BIGINT       NOT NULL COMMENT '必须来自标准目录',
    `title`              VARCHAR(100) NOT NULL,
    `description`        TEXT         NOT NULL,
    `capacity`           TINYINT      NOT NULL COMMENT '团队总人数 2-20，含发起者（D4）',
    `member_count`       TINYINT      NOT NULL DEFAULT 1 COMMENT 'ACTIVE 成员数，含发起者',
    `role_requirements`  VARCHAR(255) NULL,
    `time_slots`         JSON         NULL COMMENT '结构化时间片，见 01-domain-model.md §5',
    `location`           VARCHAR(128) NULL,
    `deadline`           DATETIME(3)  NOT NULL COMMENT '申请截止，≤ expires_at（BR-5）',
    `expires_at`         DATETIME(3)  NOT NULL COMMENT '有效期 7/15/30 天',
    `status`             VARCHAR(16)  NOT NULL COMMENT 'RECRUITING/PAUSED/FILLED/CLOSED/EXPIRED',
    `version`            INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
    `expiry_reminded_at` DATETIME(3)  NULL COMMENT '到期提醒幂等',
    `closed_at`          DATETIME(3)  NULL,
    `created_at`         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_team_status_expires` (`status`, `expires_at`),
    KEY `idx_team_course_status` (`course_id`, `status`),
    KEY `idx_team_author` (`author_id`, `status`),
    CONSTRAINT `fk_team_post_author` FOREIGN KEY (`author_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_team_post_course` FOREIGN KEY (`course_id`) REFERENCES `course` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '团队招募帖';

-- 8. 个人求组帖
CREATE TABLE `seek_post` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT,
    `author_id`          BIGINT       NOT NULL,
    `target_course_id`   BIGINT       NOT NULL COMMENT '目标课程（D3），匹配/筛选必需',
    `title`              VARCHAR(100) NOT NULL,
    `intro`              TEXT         NOT NULL COMMENT '自我介绍',
    `expected_role`      VARCHAR(64)  NOT NULL COMMENT '期望角色',
    `time_slots`         JSON         NOT NULL COMMENT '可用时间片，≥1（BR-26）',
    `accept_invitation`  TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '接受邀请开关（BR-8）',
    `expires_at`         DATETIME(3)  NOT NULL,
    `status`             VARCHAR(16)  NOT NULL COMMENT 'ACTIVE/PAUSED/CLOSED/EXPIRED',
    `version`            INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
    `expiry_reminded_at` DATETIME(3)  NULL,
    `created_at`         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_seek_status_expires` (`status`, `expires_at`),
    KEY `idx_seek_course_status` (`target_course_id`, `status`),
    KEY `idx_seek_author` (`author_id`, `status`),
    CONSTRAINT `fk_seek_post_author` FOREIGN KEY (`author_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_seek_post_course` FOREIGN KEY (`target_course_id`) REFERENCES `course` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '个人求组帖';

-- 9. 帖子技能标签（多态表，不建外键）
CREATE TABLE `post_skill` (
    `id`         BIGINT               NOT NULL AUTO_INCREMENT,
    `post_type`  ENUM ('TEAM','SEEK') NOT NULL,
    `post_id`    BIGINT               NOT NULL,
    `skill_name` VARCHAR(32)          NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_post_skill` (`post_type`, `post_id`, `skill_name`),
    KEY `idx_post_skill_name` (`skill_name`, `post_type`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '帖子技能标签';

-- 10. 申请
CREATE TABLE `application` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `team_post_id`   BIGINT       NOT NULL,
    `applicant_id`   BIGINT       NOT NULL,
    `reason`         VARCHAR(500) NOT NULL,
    `expected_role`  VARCHAR(64)  NOT NULL,
    `status`         VARCHAR(16)  NOT NULL COMMENT 'PENDING/APPROVED/REJECTED/INVALIDATED/WITHDRAWN(P1)',
    `pending_flag`   TINYINT GENERATED ALWAYS AS (CASE WHEN `status` = 'PENDING' THEN 1 ELSE NULL END) STORED COMMENT '生成列：PENDING 时为 1，配合唯一索引实现 BR-12',
    `decided_by`     BIGINT       NULL,
    `decided_at`     DATETIME(3)  NULL,
    `invalid_reason` VARCHAR(64)  NULL COMMENT 'POST_FULL/POST_CLOSED/POST_EXPIRED/BR24',
    `created_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_app_pending` (`team_post_id`, `applicant_id`, `pending_flag`),
    KEY `idx_app_applicant` (`applicant_id`, `status`),
    CONSTRAINT `fk_app_team_post` FOREIGN KEY (`team_post_id`) REFERENCES `team_post` (`id`),
    CONSTRAINT `fk_app_applicant` FOREIGN KEY (`applicant_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_app_decided_by` FOREIGN KEY (`decided_by`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '加入申请';

-- 11. 邀请
CREATE TABLE `invitation` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `team_post_id`   BIGINT       NOT NULL,
    `inviter_id`     BIGINT       NOT NULL,
    `invitee_id`     BIGINT       NOT NULL,
    `seek_post_id`   BIGINT       NULL COMMENT '被邀请时使用的求组帖（上下文）',
    `role`           VARCHAR(64)  NOT NULL COMMENT '邀请角色',
    `message`        VARCHAR(500) NULL,
    `status`         VARCHAR(16)  NOT NULL COMMENT 'PENDING/ACCEPTED/REJECTED/INVALIDATED/WITHDRAWN(P1)',
    `pending_flag`   TINYINT GENERATED ALWAYS AS (CASE WHEN `status` = 'PENDING' THEN 1 ELSE NULL END) STORED,
    `decided_at`     DATETIME(3)  NULL,
    `invalid_reason` VARCHAR(64)  NULL,
    `created_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_inv_pending` (`team_post_id`, `invitee_id`, `pending_flag`),
    KEY `idx_inv_invitee` (`invitee_id`, `status`),
    CONSTRAINT `fk_inv_team_post` FOREIGN KEY (`team_post_id`) REFERENCES `team_post` (`id`),
    CONSTRAINT `fk_inv_inviter` FOREIGN KEY (`inviter_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_inv_invitee` FOREIGN KEY (`invitee_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_inv_seek_post` FOREIGN KEY (`seek_post_id`) REFERENCES `seek_post` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '邀请';

-- 12. 成员关系（同一人同一帖最多 1 条 ACTIVE）
CREATE TABLE `membership` (
    `id`           BIGINT      NOT NULL AUTO_INCREMENT,
    `team_post_id` BIGINT      NOT NULL,
    `user_id`      BIGINT      NOT NULL,
    `role`         VARCHAR(16) NOT NULL COMMENT 'INITIATOR/MEMBER',
    `status`       VARCHAR(16) NOT NULL COMMENT 'ACTIVE/ENDED',
    `active_flag`  TINYINT GENERATED ALWAYS AS (CASE WHEN `status` = 'ACTIVE' THEN 1 ELSE NULL END) STORED COMMENT '生成列：ACTIVE 时为 1',
    `joined_at`    DATETIME(3) NOT NULL,
    `ended_at`     DATETIME(3) NULL,
    `ended_by`     BIGINT      NULL COMMENT '本人/发起者',
    `end_reason`   VARCHAR(64) NULL COMMENT 'LEFT/TEAM_ENDED',
    `created_at`   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at`   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_member_active` (`team_post_id`, `user_id`, `active_flag`),
    KEY `idx_member_user` (`user_id`, `status`),
    CONSTRAINT `fk_member_team_post` FOREIGN KEY (`team_post_id`) REFERENCES `team_post` (`id`),
    CONSTRAINT `fk_member_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`),
    CONSTRAINT `fk_member_ended_by` FOREIGN KEY (`ended_by`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '成员关系';

-- 13. 站内消息（所有事件必须落库，BR-18）
CREATE TABLE `message` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT       NOT NULL COMMENT '收件人',
    `type`          VARCHAR(32)  NOT NULL COMMENT '事件类型，见 01-domain-model.md §4',
    `title`         VARCHAR(100) NOT NULL COMMENT '不含联系方式（BR-19）',
    `content`       VARCHAR(500) NOT NULL COMMENT '不含联系方式',
    `payload`       JSON         NULL COMMENT '跳转所需 id，不含敏感字段',
    `is_read`       TINYINT(1)   NOT NULL DEFAULT 0,
    `push_status`   VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED/SKIPPED',
    `push_attempts` TINYINT      NOT NULL DEFAULT 0 COMMENT '最多 3 次',
    `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `read_at`       DATETIME(3)  NULL,
    PRIMARY KEY (`id`),
    KEY `idx_msg_user_read` (`user_id`, `is_read`, `created_at`),
    CONSTRAINT `fk_msg_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '站内消息';

-- 14. 订阅消息授权计数（一次授权一次下发）
CREATE TABLE `user_subscription` (
    `id`                 BIGINT      NOT NULL AUTO_INCREMENT,
    `user_id`            BIGINT      NOT NULL,
    `template_id`        VARCHAR(64) NOT NULL,
    `remaining_count`    INT         NOT NULL DEFAULT 0,
    `last_authorized_at` DATETIME(3) NULL,
    `updated_at`         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_subscription` (`user_id`, `template_id`),
    CONSTRAINT `fk_user_sub_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '订阅消息授权计数';

-- 15. LLM 结果缓存
CREATE TABLE `ai_cache` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT,
    `cache_key`   CHAR(64)    NOT NULL,
    `scene`       VARCHAR(32) NOT NULL COMMENT 'MATCH_REASON/POLISH',
    `output_text` TEXT        NOT NULL,
    `model`       VARCHAR(64) NULL,
    `expires_at`  DATETIME(3) NOT NULL,
    `created_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ai_cache_key` (`cache_key`),
    KEY `idx_ai_cache_expires` (`expires_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'LLM 结果缓存';

-- 16. LLM 调用计量/限流（按用户按天统计）
CREATE TABLE `ai_usage` (
    `id`         BIGINT        NOT NULL AUTO_INCREMENT,
    `user_id`    BIGINT        NOT NULL,
    `scene`      VARCHAR(32)   NOT NULL,
    `status`     VARCHAR(16)   NOT NULL,
    `tokens`     INT           NOT NULL DEFAULT 0,
    `cost`       DECIMAL(10,4) NOT NULL DEFAULT 0,
    `created_at` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_ai_usage_user_time` (`user_id`, `created_at`),
    CONSTRAINT `fk_ai_usage_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'LLM 调用计量';

-- 17. 审计日志（只追加，不更新）
CREATE TABLE `audit_log` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT,
    `actor_id`    BIGINT      NULL,
    `action`      VARCHAR(64) NOT NULL,
    `target_type` VARCHAR(32) NULL,
    `target_id`   BIGINT      NULL,
    `detail`      JSON        NULL,
    `ip`          VARCHAR(64) NULL,
    `created_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_audit_created` (`created_at`),
    CONSTRAINT `fk_audit_actor` FOREIGN KEY (`actor_id`) REFERENCES `user` (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '审计日志';
