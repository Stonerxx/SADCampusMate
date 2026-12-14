-- =====================================================================
-- 本地开发数据库初始化：用 root 在 DataGrip / mysql CLI 执行一次即可。
-- 只建库建账号；表结构由后端 Flyway 迁移自动创建，不要手工建表。
-- 用法：mysql -uroot -p < scripts/setup-db.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS `campusmate`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

-- 本地开发专用账号（与 application-local.yml 默认配置一致）
-- 可重复执行：ALTER 保证密码始终与配置一致
CREATE USER IF NOT EXISTS 'campusmate'@'localhost' IDENTIFIED BY 'campusmate123';
ALTER USER 'campusmate'@'localhost' IDENTIFIED BY 'campusmate123';
GRANT ALL PRIVILEGES ON `campusmate`.* TO 'campusmate'@'localhost';
FLUSH PRIVILEGES;

-- 验证
SHOW DATABASES LIKE 'campusmate';
