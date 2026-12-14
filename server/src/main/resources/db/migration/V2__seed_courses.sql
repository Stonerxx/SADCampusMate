-- =====================================================================
-- V2：本地演示课程种子数据（01-domain-model.md §9 可选迁移）
-- 正式数据由管理员 CSV 导入（POST /admin/courses/import，后续迭代实现）
-- =====================================================================
INSERT INTO `course`
    (`code`, `name`, `academic_year`, `term`, `target_grade`, `target_major`, `teacher`, `campus`, `is_active`, `created_by`, `created_at`, `updated_at`)
VALUES
    ('SE101',  '软件工程课程设计',   '2026-2027', '1', '2023级', '计算机科学与技术', '王老师', '主校区', 1, NULL, NOW(3), NOW(3)),
    ('DB201',  '数据库系统课程设计', '2026-2027', '1', '2023级', '软件工程',         '李老师', '主校区', 1, NULL, NOW(3), NOW(3)),
    ('WEB305', 'Web 开发课程设计',   '2026-2027', '1', NULL,     NULL,               NULL,     NULL,     1, NULL, NOW(3), NOW(3));
