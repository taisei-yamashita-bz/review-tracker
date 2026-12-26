package com.example.reviewtracker;

import java.time.LocalDate;

import org.apache.ibatis.session.SqlSession;
import org.springframework.jdbc.core.JdbcTemplate;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;

/** 一覧のテストで使うデータ。@Transactional を付けたテストの中だけで使う。 */
class FindingTestData {

    private final JdbcTemplate jdbcTemplate;
    private final SqlSession sqlSession;
    private Long documentId;
    private Long reporterId;

    FindingTestData(JdbcTemplate jdbcTemplate, SqlSession sqlSession) {
        this.jdbcTemplate = jdbcTemplate;
        this.sqlSession = sqlSession;
    }

    void clear() {
        jdbcTemplate.update("DELETE FROM finding_histories");
        jdbcTemplate.update("DELETE FROM findings");
        jdbcTemplate.update("DELETE FROM documents");
        jdbcTemplate.update("DELETE FROM users");
    }

    long insertUser(String name, String role) {
        jdbcTemplate.update("INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, 'unused', ?)",
                name, "user-" + System.nanoTime() + "@example.com", role);
        return lastInsertId();
    }

    long insertFinding(String location, Severity severity, FindingStatus status, long assigneeId,
            LocalDate dueDate) {
        if (documentId == null) {
            jdbcTemplate.update("INSERT INTO documents (name, edition) VALUES ('テスト用設計書', '第2.0版')");
            documentId = lastInsertId();
            reporterId = insertUser("登録した人", "REVIEWER");
        }
        jdbcTemplate.update("""
                INSERT INTO findings (document_id, location, content, severity, status, reporter_id, assignee_id, due_date)
                VALUES (?, ?, 'テスト用の内容', ?, ?, ?, ?, ?)
                """, documentId, location, severity.name(), status.name(), reporterId, assigneeId, dueDate);
        // MyBatisは同じトランザクションの検索結果を覚えている。JdbcTemplateでの登録には気づかないため、消しておく
        sqlSession.clearCache();
        return lastInsertId();
    }

    private long lastInsertId() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
