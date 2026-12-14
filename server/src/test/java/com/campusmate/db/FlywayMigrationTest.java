package com.campusmate.db;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Flyway V1 迁移在真实 MySQL 8 上的验证：
 * - 17 张表全部建出；
 * - 生成列 pending_flag + 唯一索引实现 BR-12（同一人同一帖最多 1 条 PENDING）。
 * 本机没装 Docker 时自动跳过（CONTRIBUTING §6.1 用 Testcontainers；CI 有 Docker）。
 */
@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "app.jwt.secret=test-only-0123456789abcdef0123456789abcdef"
})
@Testcontainers(disabledWithoutDocker = true)
class FlywayMigrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("campusmate");

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Test
    void v1CreatesAllTables() {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name IN (
                  'user','user_skill','user_contact','user_session','course','course_import',
                  'team_post','seek_post','post_skill','application','invitation','membership',
                  'message','user_subscription','ai_cache','ai_usage','audit_log')
                """, Integer.class);
        assertEquals(17, count);
    }

    @Test
    void pendingFlagUniqueIndexEnforcesBr12() {
        jdbc.update("""
                INSERT INTO user (id, openid, nickname, role, status)
                VALUES (1, 'o1', 'tester', 'STUDENT', 'ACTIVE')
                """);
        jdbc.update("""
                INSERT INTO course (id, code, name, academic_year, term)
                VALUES (1, 'CS101', '数据库', '2026-2027', '1')
                """);
        jdbc.update("""
                INSERT INTO team_post (id, author_id, course_id, title, description, capacity, deadline, expires_at, status)
                VALUES (1, 1, 1, 't', 'd', 4, NOW(3), NOW(3), 'RECRUITING')
                """);

        // 第 1 条 PENDING 成功
        jdbc.update("""
                INSERT INTO application (team_post_id, applicant_id, reason, expected_role, status)
                VALUES (1, 1, 'r1', 'role', 'PENDING')
                """);
        // 第 2 条 PENDING 被唯一索引拦住（BR-12 数据库兜底）
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO application (team_post_id, applicant_id, reason, expected_role, status)
                VALUES (1, 1, 'r2', 'role', 'PENDING')
                """));
        // 历史行 REJECTED 后（pending_flag 为 NULL），可以再次 PENDING
        jdbc.update("UPDATE application SET status = 'REJECTED' WHERE id = 1");
        jdbc.update("""
                INSERT INTO application (team_post_id, applicant_id, reason, expected_role, status)
                VALUES (1, 1, 'r3', 'role', 'PENDING')
                """);
    }
}
