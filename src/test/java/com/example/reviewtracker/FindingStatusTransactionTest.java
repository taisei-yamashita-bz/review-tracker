package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;
import com.example.reviewtracker.service.FindingAction;
import com.example.reviewtracker.service.FindingConflictException;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.LoginUser;

/**
 * 状態の変更の同時実行と、途中で失敗したときの取り消し。
 * サービス自身のトランザクションを確かめるため、@Transactional を付けない。
 * 開発用のデータを消さないよう、ここで登録した行だけを後始末する。
 */
@SpringBootTest
class FindingStatusTransactionTest {

    private static final String DEVELOPER_EMAIL = "status-transaction-developer@example.com";
    private static final String DOCUMENT_NAME = "状態変更テスト用設計書";

    @Autowired
    private FindingService findingService;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @MockitoSpyBean
    private FindingMapper findingMapper;

    private LoginUser developer;
    private long findingId;

    @BeforeEach
    void 対応中の指摘を登録する() {
        deleteOwnRows();
        userMapper.insert(new User(null, "担当の人", DEVELOPER_EMAIL, "unused", Role.DEVELOPER));
        User user = userMapper.findByEmail(DEVELOPER_EMAIL).orElseThrow();
        developer = new LoginUser(user.id(), user.name(), user.email(), user.passwordHash(), user.role());
        jdbcTemplate.update("INSERT INTO documents (name, edition) VALUES (?, '第1.0版')", DOCUMENT_NAME);
        jdbcTemplate.update("""
                INSERT INTO findings (document_id, location, content, severity, status, reporter_id, assignee_id,
                                      due_date, resolution)
                SELECT id, '箇所', '本文', 'HIGH', 'IN_PROGRESS', ?, ?, ?, '前の対応内容'
                  FROM documents WHERE name = ?
                """, user.id(), user.id(), LocalDate.now(), DOCUMENT_NAME);
        findingId = jdbcTemplate.queryForObject(
                "SELECT id FROM findings WHERE assignee_id = ?", Long.class, user.id());
    }

    @AfterEach
    void deleteOwnRows() {
        jdbcTemplate.update("""
                DELETE h FROM finding_histories h
                  JOIN findings f ON f.id = h.finding_id
                  JOIN users u ON u.id = f.assignee_id
                 WHERE u.email = ?
                """, DEVELOPER_EMAIL);
        jdbcTemplate.update("DELETE f FROM findings f JOIN users u ON u.id = f.assignee_id WHERE u.email = ?",
                DEVELOPER_EMAIL);
        jdbcTemplate.update("DELETE FROM documents WHERE name = ?", DOCUMENT_NAME);
        jdbcTemplate.update("DELETE FROM users WHERE email = ?", DEVELOPER_EMAIL);
    }

    @Test
    void 同時に実行しても成功するのは1つだけで履歴も1行だけ増える() throws Exception {
        // 2つとも同じversionを読み終えてから、更新へ進ませる
        CyclicBarrier bothRead = new CyclicBarrier(2);
        doAnswer(invocation -> {
            // mapperはインターフェースのため、callRealMethod()ではなく、スパイの委譲先で本物のSQLを実行する
            Object finding = mockingDetails(findingMapper).getMockCreationSettings().getDefaultAnswer()
                    .answer(invocation);
            bothRead.await(10, TimeUnit.SECONDS);
            return finding;
        }).when(findingMapper).findDetail(findingId);

        List<String> succeeded = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Map<String, Future<?>> futures = Map.of(
                    "対応A", executor.submit(() -> requestReview("対応A")),
                    "対応B", executor.submit(() -> requestReview("対応B")));
            for (Map.Entry<String, Future<?>> entry : futures.entrySet()) {
                try {
                    entry.getValue().get(30, TimeUnit.SECONDS);
                    succeeded.add(entry.getKey());
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
        }

        assertThat(failures).singleElement().isInstanceOf(FindingConflictException.class);
        assertThat(succeeded).hasSize(1);
        // 2つとも更新まで進み、更新件数で競合を見つけている
        verify(findingMapper, times(2)).updateStatus(anyLong(), anyInt(), any(), any(), any());
        assertThat(finding()).containsEntry("status", "IN_REVIEW").containsEntry("version", 1)
                .containsEntry("resolution", succeeded.getFirst());
        assertThat(historyComments()).containsExactlyElementsOf(succeeded);
    }

    @Test
    void 履歴の追加に失敗したら状態の更新も取り消される() {
        Map<String, Object> before = finding();
        doThrow(new DataIntegrityViolationException("履歴の追加に失敗"))
                .when(findingMapper).insertHistory(anyLong(), any(), any(), any(), anyLong(), any());

        assertThatThrownBy(() -> requestReview("新しい対応内容"))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 状態の更新までは進んだうえで、取り消されている
        verify(findingMapper).updateStatus(anyLong(), anyInt(), any(), any(), any());
        assertThat(finding()).isEqualTo(before);
        assertThat(historyComments()).isEmpty();
    }

    private void requestReview(String resolution) {
        findingService.changeStatus(developer, findingId, FindingAction.REQUEST_REVIEW, 0, resolution);
    }

    private Map<String, Object> finding() {
        return jdbcTemplate.queryForMap("SELECT * FROM findings WHERE id = ?", findingId);
    }

    private List<String> historyComments() {
        return jdbcTemplate.queryForList(
                "SELECT comment FROM finding_histories WHERE finding_id = ?", String.class, findingId);
    }
}
