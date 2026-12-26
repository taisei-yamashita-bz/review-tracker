package com.example.reviewtracker;

import java.time.LocalDate;

import org.apache.ibatis.session.SqlSession;
import org.springframework.jdbc.core.JdbcTemplate;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;

/** 一覧と詳細のテストで使うデータ。@Transactional を付けたテストの中だけで使う。 */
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

    /** 文章を指定して登録する。resolutionは、対応内容がまだなければnull。 */
    long insertFindingWithText(String content, String resolution, FindingStatus status, long assigneeId,
            LocalDate dueDate) {
        long id = insertFinding("箇所", Severity.HIGH, status, assigneeId, dueDate);
        jdbcTemplate.update("UPDATE findings SET content = ?, resolution = ? WHERE id = ?", content, resolution, id);
        sqlSession.clearCache();
        return id;
    }

    /** operatedAtUtcは、時間帯の変換が入らないよう、文字列のまま保存する。 */
    void insertHistory(long findingId, FindingStatus from, FindingStatus to, String comment, long operatorId,
            String operatedAtUtc) {
        jdbcTemplate.update("""
                INSERT INTO finding_histories (finding_id, from_status, to_status, comment, operator_id, operated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, findingId, from == null ? null : from.name(), to.name(), comment, operatorId, operatedAtUtc);
        sqlSession.clearCache();
    }

    private long lastInsertId() {
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
