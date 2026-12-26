package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.mapper.DemoDataMapper;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;
import com.example.reviewtracker.service.DemoFindingInitializer;
import com.example.reviewtracker.service.DemoUserInitializer;

/** 架空の指摘の登録。DemoUserInitializerTestと同じ理由で、直接作って動かす。 */
@SpringBootTest
@Transactional
class DemoFindingInitializerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-06-14T15:30:00Z"), ZoneId.of("Asia/Tokyo"));
    private static final LocalDateTime NOW_UTC = LocalDateTime.of(2026, 6, 14, 15, 30);

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private FindingMapper findingMapper;
    @Autowired
    private DemoDataMapper demoDataMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SqlSession sqlSession;

    private FindingTestData data;

    @BeforeEach
    void データを空にする() {
        data = new FindingTestData(jdbcTemplate, sqlSession);
        data.clear();
    }

    @Test
    void 設計書3件と指摘25件を登録し2回目は何もしない() {
        insertDemoUsers();

        run();
        run();

        assertThat(count("documents")).isEqualTo(3);
        assertThat(count("findings")).isEqualTo(25);
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT status FROM findings", String.class))
                .containsExactlyInAnyOrder("OPEN", "IN_PROGRESS", "IN_REVIEW", "DONE");
    }

    @Test
    void 期限は起動日を基準に決まり期限切れと今日が期限のものを含む() {
        insertDemoUsers();
        run();

        assertThat(countWhere("due_date < ? AND status <> 'DONE'")).isPositive();
        assertThat(countWhere("due_date < ? AND status = 'DONE'")).isPositive();
        assertThat(countWhere("due_date = ? AND status <> 'DONE'")).isPositive();
        assertThat(countWhere("due_date > ?")).isPositive();
    }

    @Test
    void 指摘が1件でもあれば登録しない() {
        insertDemoUsers();
        long assignee = data.insertUser("担当の人", "DEVELOPER");
        data.insertFinding("既存の指摘", Severity.LOW, FindingStatus.OPEN, assignee, TODAY);

        run();

        assertThat(count("findings")).isEqualTo(1);
        assertThat(count("finding_histories")).isZero();
    }

    @Test
    void 架空の利用者が足りなければ何も登録せずに失敗する() {
        insertDemoUsers();
        jdbcTemplate.update("DELETE FROM users WHERE email = 'developer-b@example.com'");

        assertThatThrownBy(this::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("developer-b@example.com");

        assertThat(count("documents")).isZero();
        assertThat(count("findings")).isZero();
    }

    @Test
    void すべての指摘で今の姿と履歴が一致し操作者も権限の表に合う() {
        insertDemoUsers();
        run();

        List<Map<String, Object>> findings = jdbcTemplate.queryForList("SELECT * FROM findings");
        assertThat(findings).hasSize(25).allSatisfy(this::assertConsistent);
    }

    private void assertConsistent(Map<String, Object> finding) {
        List<Map<String, Object>> histories = jdbcTemplate.queryForList("""
                SELECT h.*, u.role AS operator_role
                  FROM finding_histories h
                  JOIN users u ON u.id = h.operator_id
                 WHERE h.finding_id = ?
                 ORDER BY h.id
                """, finding.get("id"));
        Object assignee = finding.get("assignee_id");
        Object previousStatus = null;
        LocalDateTime previousTime = null;
        Object latestResolution = null;

        for (Map<String, Object> history : histories) {
            Object operator = history.get("operator_id");
            Object role = history.get("operator_role");
            Object comment = history.get("comment");
            LocalDateTime operatedAt = (LocalDateTime) history.get("operated_at");

            assertThat(history.get("from_status")).isEqualTo(previousStatus);
            if (previousTime != null) {
                assertThat(operatedAt).isAfter(previousTime);
            }
            // docs/02のT-01〜T-05
            String transition = history.get("from_status") + "→" + history.get("to_status");
            switch (transition) {
                case "null→OPEN" -> {
                    assertThat(role).isEqualTo("REVIEWER");
                    assertThat(operator).isEqualTo(finding.get("reporter_id"));
                }
                case "OPEN→IN_PROGRESS" -> assertThat(operator).isEqualTo(assignee);
                case "IN_PROGRESS→IN_REVIEW" -> {
                    assertThat(operator).isEqualTo(assignee);
                    assertThat((String) comment).isNotBlank();
                    latestResolution = comment;
                }
                case "IN_REVIEW→IN_PROGRESS", "IN_REVIEW→DONE" -> {
                    assertThat(role).isEqualTo("APPROVER");
                    assertThat(operator).isNotEqualTo(assignee);
                    if (Objects.equals(history.get("to_status"), "IN_PROGRESS")) {
                        assertThat((String) comment).isNotBlank();
                    }
                }
                default -> throw new AssertionError("表にない移り変わり：" + transition);
            }
            previousStatus = history.get("to_status");
            previousTime = operatedAt;
        }

        assertThat(finding.get("status")).isEqualTo(previousStatus);
        assertThat(finding.get("resolution")).isEqualTo(latestResolution);
        assertThat(finding.get("version")).isEqualTo(histories.size() - 1);
        assertThat(finding.get("created_at")).isEqualTo(histories.getFirst().get("operated_at"));
        assertThat(finding.get("updated_at")).isEqualTo(previousTime);
        assertThat(previousTime).isBeforeOrEqualTo(NOW_UTC);
        // 期限は、登録した日（日本時間）以降
        LocalDate registeredOn = ((LocalDateTime) finding.get("created_at")).plusHours(9).toLocalDate();
        assertThat(((java.sql.Date) finding.get("due_date")).toLocalDate()).isAfterOrEqualTo(registeredOn);
    }

    private void insertDemoUsers() {
        new DemoUserInitializer(userMapper, passwordEncoder, "demo-test-password")
                .run(new DefaultApplicationArguments());
    }

    private void run() {
        new DemoFindingInitializer(userMapper, findingMapper, demoDataMapper, CLOCK)
                .run(new DefaultApplicationArguments());
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private int countWhere(String condition) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM findings WHERE " + condition, Integer.class, TODAY);
    }
}
