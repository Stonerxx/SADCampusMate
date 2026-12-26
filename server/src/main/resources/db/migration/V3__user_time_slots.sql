-- =====================================================================
-- CampusMate V3：个人默认可用时间片（03-api-permissions-events.md §8.4）
-- 无求组帖时参与匹配的时间维度；发布新帖可预填，不影响已有帖子。
-- JSON 数组文本，元素格式 WEEKDAY_DAYTIME（如 MON_EVENING）。
-- =====================================================================

ALTER TABLE `user`
    ADD COLUMN `time_slots` VARCHAR(255) NULL
        COMMENT '个人默认可用时间片 JSON 数组，如 ["MON_EVENING","WED_EVENING"]'
        AFTER `major`;
