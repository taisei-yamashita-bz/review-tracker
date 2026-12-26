package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.example.reviewtracker.domain.NewFinding;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.LoginUser;

/**
 * 登録の途中で失敗したときの取り消し。
 * サービス自身のトランザクションを確かめるため、@Transactional を付けない。
 * 開発用のデータを消さないよう、ここで登録した行だけを後始末する。
 */
@SpringBootTest
class FindingCreateRollbackTest {

    private static final String REVIEWER_EMAIL = "rollback-reviewer@example.com";
    private static final String DEVELOPER_EMAIL = "rollback-developer@example.com";
    private static final String DOCUMENT_NAME = "取り消しテスト用設計書";

    @Autowired
    private FindingService findingService;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @MockitoSpyBean
    private FindingMapper findingMapper;

    private LoginUser reviewer;
    private NewFinding input;

    @BeforeEach
    void 利用者と設計書を登録する() {
        deleteOwnRows();
        userMapper.insert(new User(null, "指摘の人", REVIEWER_EMAIL, "unused", Role.REVIEWER));
        userMapper.insert(new User(null, "担当の人", DEVELOPER_EMAIL, "unused", Role.DEVELOPER));
        jdbcTemplate.update("INSERT INTO documents (name, edition) VALUES (?, '第1.0版')", DOCUMENT_NAME);

        User user = userMapper.findByEmail(REVIEWER_EMAIL).orElseThrow();
        reviewer = new LoginUser(user.id(), user.name(), user.email(), user.passwordHash(), user.role());
        Long documentId = jdbcTemplate.queryForObject(
                "SELECT id FROM documents WHERE name = ?", Long.class, DOCUMENT_NAME);
        input = new NewFinding(documentId, "箇所", "本文", Severity.HIGH,
                userMapper.findByEmail(DEVELOPER_EMAIL).orElseThrow().id(), LocalDate.now().plusDays(7));
    }

    @AfterEach
    void deleteOwnRows() {
        jdbcTemplate.update("""
                DELETE h FROM finding_histories h
                  JOIN findings f ON f.id = h.finding_id
                  JOIN users u ON u.id = f.reporter_id
                 WHERE u.email = ?
                """, REVIEWER_EMAIL);
        jdbcTemplate.update("DELETE f FROM findings f JOIN users u ON u.id = f.reporter_id WHERE u.email = ?",
                REVIEWER_EMAIL);
        jdbcTemplate.update("DELETE FROM documents WHERE name = ?", DOCUMENT_NAME);
        jdbcTemplate.update("DELETE FROM users WHERE email IN (?, ?)", REVIEWER_EMAIL, DEVELOPER_EMAIL);
    }

    @Test
    void 履歴の追加に失敗したら指摘も登録されない() {
        doThrow(new DataIntegrityViolationException("履歴の追加に失敗"))
                .when(findingMapper).insertHistory(anyLong(), any(), any(), any(), anyLong(), any());

        assertThatThrownBy(() -> findingService.create(reviewer, input))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 指摘の追加までは進んだうえで、取り消されている
        verify(findingMapper).insert(any(), any(), anyLong(), any());
        assertThat(countFindings()).isZero();
    }

    @Test
    void 履歴の追加に成功すれば指摘が残る() {
        findingService.create(reviewer, input);

        assertThat(countFindings()).isEqualTo(1);
    }

    private int countFindings() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM findings WHERE reporter_id = ?", Integer.class, reviewer.getId());
    }
}
