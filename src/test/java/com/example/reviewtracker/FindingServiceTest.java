package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Assignee;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.service.FindingPage;
import com.example.reviewtracker.service.FindingService;

/**
 * F-02 指摘一覧の絞り込み、並び順、ページ分け、期限切れの判定。
 * 行の削除も登録も、@Transactional により各テストの終わりに取り消される。
 */
@SpringBootTest
@Transactional
class FindingServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final FindingFilter NO_FILTER = new FindingFilter(null, null, null);

    @TestBean
    private Clock clock;

    /** 日本時間は6月15日0時30分、UTCではまだ6月14日。 */
    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-14T15:30:00Z"), ZoneId.of("Asia/Tokyo"));
    }

    @Autowired
    private FindingService findingService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SqlSession sqlSession;

    private FindingTestData data;
    private long developer;
    private long approver;

    @BeforeEach
    void データを空にして利用者を登録する() {
        data = new FindingTestData(jdbcTemplate, sqlSession);
        data.clear();
        developer = data.insertUser("担当の人", "DEVELOPER");
        approver = data.insertUser("承認の人", "APPROVER");
    }

    @Test
    void 状態と担当者と重要度を1つずつでも組み合わせても絞り込める() {
        // 4状態×担当者2人×3重要度の24件を1件ずつ用意し、すべての条件の組み合わせを試す
        for (FindingStatus status : FindingStatus.values()) {
            for (long assignee : List.of(developer, approver)) {
                for (Severity severity : Severity.values()) {
                    data.insertFinding("箇所", severity, status, assignee, TODAY);
                }
            }
        }

        assertFiltered(new FindingFilter(FindingStatus.OPEN, null, null), 6);
        assertFiltered(new FindingFilter(null, developer, null), 12);
        assertFiltered(new FindingFilter(null, null, Severity.HIGH), 8);
        assertFiltered(new FindingFilter(FindingStatus.IN_REVIEW, approver, null), 3);
        assertFiltered(new FindingFilter(FindingStatus.DONE, null, Severity.LOW), 2);
        assertFiltered(new FindingFilter(null, developer, Severity.MEDIUM), 4);
        assertFiltered(new FindingFilter(FindingStatus.IN_PROGRESS, approver, Severity.HIGH), 1);
        assertThat(findingService.findPage(NO_FILTER, 1).totalCount()).isEqualTo(24);
    }

    @Test
    void 期限の近い順に並び同じ期限なら番号順になる() {
        long later = insertOpen(TODAY.plusDays(3));
        long sameFirst = insertOpen(TODAY.plusDays(1));
        long sameSecond = insertOpen(TODAY.plusDays(1));
        long earliest = insertOpen(TODAY.minusDays(2));

        assertThat(ids(findingService.findPage(NO_FILTER, 1)))
                .containsExactly(earliest, sameFirst, sameSecond, later);
    }

    @Test
    void 完了した指摘は期限が古くても未完了の後ろに並ぶ() {
        long doneLater = insert(FindingStatus.DONE, TODAY.minusDays(5));
        long doneEarliest = insert(FindingStatus.DONE, TODAY.minusDays(10));
        long doneSameAsLater = insert(FindingStatus.DONE, TODAY.minusDays(5));
        // 未完了の3状態は区別せず、期限の近い順に並べる
        long open = insert(FindingStatus.OPEN, TODAY.plusDays(3));
        long inReview = insert(FindingStatus.IN_REVIEW, TODAY.plusDays(1));
        long inProgress = insert(FindingStatus.IN_PROGRESS, TODAY.plusDays(2));

        assertThat(ids(findingService.findPage(NO_FILTER, 1)))
                .containsExactly(inReview, inProgress, open, doneEarliest, doneLater, doneSameAsLater);
    }

    @Test
    void 完了した指摘は期限が古くても2ページ目に回る() {
        long done = insert(FindingStatus.DONE, TODAY.minusDays(10));
        for (int i = 0; i < 20; i++) {
            insertOpen(TODAY);
        }

        assertThat(ids(findingService.findPage(NO_FILTER, 1))).hasSize(20).doesNotContain(done);
        assertThat(ids(findingService.findPage(NO_FILTER, 2))).containsExactly(done);
    }

    @Test
    void 指摘が20件なら1ページで21件なら2ページになる() {
        for (int i = 0; i < 20; i++) {
            insertOpen(TODAY);
        }
        FindingPage twenty = findingService.findPage(NO_FILTER, 1);
        assertThat(twenty.rows()).hasSize(20);
        assertThat(twenty.totalPages()).isEqualTo(1);
        assertThat(twenty.hasNext()).isFalse();

        long last = insertOpen(TODAY);
        FindingPage first = findingService.findPage(NO_FILTER, 1);
        assertThat(first.rows()).hasSize(20);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.hasNext()).isTrue();

        FindingPage second = findingService.findPage(NO_FILTER, 2);
        assertThat(ids(second)).containsExactly(last);
        assertThat(second.hasPrevious()).isTrue();
        assertThat(second.hasNext()).isFalse();
    }

    @Test
    void 最後より後ろのページを指定すると最後のページになる() {
        for (int i = 0; i < 21; i++) {
            insertOpen(TODAY);
        }

        assertThat(findingService.findPage(NO_FILTER, 3))
                .isEqualTo(findingService.findPage(NO_FILTER, 2));
        assertThat(findingService.findPage(NO_FILTER, Integer.MAX_VALUE).page()).isEqualTo(2);
    }

    @Test
    void 指摘が0件なら1ページ目として扱う() {
        assertThat(findingService.findPage(NO_FILTER, 5)).isEqualTo(new FindingPage(List.of(), 0, 1, 1));
    }

    @Test
    void 昨日が期限の未完了だけが期限切れになる() {
        for (FindingStatus status : FindingStatus.values()) {
            data.insertFinding("昨日", Severity.HIGH, status, developer, TODAY.minusDays(1));
            data.insertFinding("今日", Severity.HIGH, status, developer, TODAY);
        }

        assertThat(findingService.findPage(NO_FILTER, 1).rows()).hasSize(8).allSatisfy(row ->
                assertThat(row.overdue()).isEqualTo(row.finding().location().equals("昨日")
                        && row.finding().status() != FindingStatus.DONE));
    }

    @Test
    void 担当者の選択肢は担当者と承認者だけになる() {
        data.insertUser("指摘する人", "REVIEWER");

        assertThat(findingService.findAssignees()).containsExactly(
                new Assignee(developer, "担当の人"), new Assignee(approver, "承認の人"));
    }

    private void assertFiltered(FindingFilter filter, int expectedCount) {
        FindingPage page = findingService.findPage(filter, 1);
        assertThat(page.totalCount()).isEqualTo(expectedCount);
        assertThat(page.rows()).hasSize(expectedCount).allSatisfy(row -> {
            if (filter.status() != null) {
                assertThat(row.finding().status()).isEqualTo(filter.status());
            }
            if (filter.assigneeId() != null) {
                assertThat(row.finding().assigneeName())
                        .isEqualTo(filter.assigneeId() == developer ? "担当の人" : "承認の人");
            }
            if (filter.severity() != null) {
                assertThat(row.finding().severity()).isEqualTo(filter.severity());
            }
        });
    }

    private long insertOpen(LocalDate dueDate) {
        return insert(FindingStatus.OPEN, dueDate);
    }

    private long insert(FindingStatus status, LocalDate dueDate) {
        return data.insertFinding("箇所", Severity.MEDIUM, status, developer, dueDate);
    }

    private static List<Long> ids(FindingPage page) {
        return page.rows().stream().map(row -> row.finding().id()).toList();
    }
}
