-- =====================================================================
-- CampusMate V4：答辩反馈整改——数据库轻量化（GitHub #16）
-- 17 表 → 13 表：
--   1) user_contact 并入 user（phone/qq/phone_visible/qq_visible）
--   2) user_skill   并入 user.skills（JSON 数组）
--   3) post_skill   并入 team_post.skills / seek_post.skills（JSON 数组）
--   4) audit_log    删除（无代码引用，纯预留）
-- V1 保持不动（Flyway checksum），本迁移先迁移数据再删表。
-- =====================================================================

-- 1. user 增加联系方式与技能标签列（原 user_contact / user_skill）
ALTER TABLE `user`
    ADD COLUMN `phone`         VARCHAR(20) NULL COMMENT '手机号（原 user_contact，SEC-3）' AFTER `major`,
    ADD COLUMN `qq`            VARCHAR(20) NULL COMMENT 'QQ（原 user_contact，SEC-3）' AFTER `phone`,
    ADD COLUMN `phone_visible` TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '手机号可见开关' AFTER `qq`,
    ADD COLUMN `qq_visible`    TINYINT(1)  NOT NULL DEFAULT 0 COMMENT 'QQ 可见开关' AFTER `phone_visible`,
    ADD COLUMN `skills`        JSON        NULL COMMENT '个人技能标签数组（原 user_skill）' AFTER `qq_visible`;

-- 2. 帖子增加技能标签列（原 post_skill）
ALTER TABLE `team_post` ADD COLUMN `skills` JSON NULL COMMENT '技能标签数组' AFTER `role_requirements`;
ALTER TABLE `seek_post` ADD COLUMN `skills` JSON NULL COMMENT '技能标签数组' AFTER `expected_role`;

-- 3. 数据迁移：联系方式（1:1）
UPDATE `user` u
    JOIN `user_contact` c ON c.`user_id` = u.`id`
SET u.`phone`         = c.`phone`,
    u.`qq`            = c.`qq`,
    u.`phone_visible` = c.`phone_visible`,
    u.`qq_visible`    = c.`qq_visible`;

-- 3. 数据迁移：个人技能标签 → JSON 数组
UPDATE `user` u
SET u.`skills` = (SELECT JSON_ARRAYAGG(`skill_name`)
                  FROM (SELECT `skill_name`
                        FROM `user_skill`
                        WHERE `user_id` = u.`id`
                        ORDER BY `skill_name`) t);

-- 3. 数据迁移：帖子技能标签 → JSON 数组
UPDATE `team_post` p
SET p.`skills` = (SELECT JSON_ARRAYAGG(`skill_name`)
                  FROM (SELECT `skill_name`
                        FROM `post_skill`
                        WHERE `post_type` = 'TEAM' AND `post_id` = p.`id`
                        ORDER BY `skill_name`) t);

UPDATE `seek_post` p
SET p.`skills` = (SELECT JSON_ARRAYAGG(`skill_name`)
                  FROM (SELECT `skill_name`
                        FROM `post_skill`
                        WHERE `post_type` = 'SEEK' AND `post_id` = p.`id`
                        ORDER BY `skill_name`) t);

-- 4. 删除已并入/未使用的表
DROP TABLE `user_skill`;
DROP TABLE `user_contact`;
DROP TABLE `post_skill`;
DROP TABLE `audit_log`;
