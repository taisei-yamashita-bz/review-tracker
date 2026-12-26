package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.service.LoginUser;

/**
 * F-05 状態の変更。画面からの送信が、データベースにどう残るかまで確かめる。
 * 期待値は、実装のFindingActionを使わず、docs/02の表から直接書く。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FindingStatusTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final int VERSION = 3;
    private static final String CONFLICT = "画面を開いた後に、この指摘が更新されました。最新の内容を確認してください";
    private static final String INVALID_STATUS = "今の状態ではこの操作はできません。最新の内容を確認してください";
    private static final String UNSENT = "入力した文章</label>";

    @TestBean
    private Clock clock;

    /** 日本時間は6月15日0時30分、UTCではまだ6月14日。 */
    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-14T15:30:00Z"), ZoneId.of("Asia/Tokyo"));
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SqlSession sqlSession;

    private FindingTestData data;
    private LoginUser reviewer;
    private LoginUser developer;
    private LoginUser otherDeveloper;
    private LoginUser approver;
    private LoginUser otherApprover;

    @BeforeEach
    void データを空にして利用者を登録する() {
        data = new FindingTestData(jdbcTemplate, sqlSession);
        data.clear();
        reviewer = insertUser("指摘の人", Role.REVIEWER);
        developer = insertUser("担当の人", Role.DEVELOPER);
        otherDeveloper = insertUser("別の担当の人", Role.DEVELOPER);
        approver = insertUser("承認の人", Role.APPROVER);
        otherApprover = insertUser("別の承認の人", Role.APPROVER);
    }

    /** 権限のある人が、4つの操作を4つの状態すべてで試す。toが空の12通りは拒否される。 */
    @ParameterizedTest
    @CsvSource({
            "start,          OPEN,        IN_PROGRESS",
            "start,          IN_PROGRESS, ",
            "start,          IN_REVIEW,   ",
            "start,          DONE,        ",
            "request-review, OPEN,        ",
            "request-review, IN_PROGRESS, IN_REVIEW",
            "request-review, IN_REVIEW,   ",
            "request-review, DONE,        ",
            "reject,         OPEN,        ",
            "reject,         IN_PROGRESS, ",
            "reject,         IN_REVIEW,   IN_PROGRESS",
            "reject,         DONE,        ",
            "approve,        OPEN,        ",
            "approve,        IN_PROGRESS, ",
            "approve,        IN_REVIEW,   DONE",
            "approve,        DONE,        "})
    void 操作と状態の16通りのうち4通りだけ成功する(String action, FindingStatus from, FindingStatus to)
            throws Exception {
        long id = insertFinding(from, developer);
        boolean byAssignee = action.equals("start") || action.equals("request-review");
        LoginUser operator = byAssignee ? developer : approver;
        // 文章が不要な操作にも送り、保存されないことを確かめる
        MockHttpServletRequestBuilder request = change(id, action, VERSION, "送った文章");

        if (to == null) {
            String html = assertRejected(id, request, operator, 409);
            assertThat(html).contains(INVALID_STATUS).doesNotContain(CONFLICT);
            return;
        }
        assertSucceeded(id, request, operator);

        boolean hasComment = action.equals("request-review") || action.equals("reject");
        assertThat(finding(id)).containsEntry("status", to.name())
                .containsEntry("version", VERSION + 1)
                .containsEntry("resolution", action.equals("request-review") ? "送った文章" : "前の対応内容");
        assertThat(histories(id)).hasSize(1);
        assertThat(histories(id).getFirst()).containsEntry("from_status", from.name())
                .containsEntry("to_status", to.name())
                .containsEntry("comment", hasComment ? "送った文章" : null)
                .containsEntry("operator_id", operator.getId());
        // 日時はUTCで保存する。時間帯の変換が入らないよう、文字列にして比べる
        assertThat(jdbcTemplate.queryForMap("""
                SELECT CAST(f.updated_at AS CHAR) AS updated_at, CAST(h.operated_at AS CHAR) AS operated_at
                  FROM findings f JOIN finding_histories h ON h.finding_id = f.id
                 WHERE f.id = ?
                """, id).values()).containsOnly("2026-06-14 15:30:00.000000");
    }

    @Test
    void 担当ではない人は着手も確認依頼もできない() throws Exception {
        long open = insertFinding(FindingStatus.OPEN, developer);
        long inProgress = insertFinding(FindingStatus.IN_PROGRESS, developer);

        for (LoginUser other : List.of(otherDeveloper, approver, reviewer)) {
            assertAccessDenied(open, "start", other);
            assertAccessDenied(inProgress, "request-review", other);
        }
    }

    @Test
    void 担当の承認者は着手も確認依頼もできるが承認も差し戻しもできない() throws Exception {
        long id = insertFinding(FindingStatus.OPEN, approver);
        assertSucceeded(id, change(id, "start", VERSION, null), approver);
        assertSucceeded(id, change(id, "request-review", VERSION + 1, "対応した"), approver);

        assertAccessDenied(id, "approve", VERSION + 2, approver);
        assertAccessDenied(id, "reject", VERSION + 2, approver);

        assertSucceeded(id, change(id, "approve", VERSION + 2, null), otherApprover);
    }

    @Test
    void 指摘者と担当者は承認も差し戻しもできない() throws Exception {
        long id = insertFinding(FindingStatus.IN_REVIEW, developer);

        for (LoginUser other : List.of(reviewer, developer, otherDeveloper)) {
            assertAccessDenied(id, "approve", other);
            assertAccessDenied(id, "reject", other);
        }
    }

    @Test
    void 差し戻した後に再び確認依頼でき前回の対応内容が履歴に残る() throws Exception {
        long id = insertFinding(FindingStatus.IN_PROGRESS, developer);

        assertSucceeded(id, change(id, "request-review", VERSION, "1回目の対応"), developer);
        assertSucceeded(id, change(id, "reject", VERSION + 1, "足りない点がある"), approver);
        assertThat(finding(id)).containsEntry("resolution", "1回目の対応");
        assertSucceeded(id, change(id, "request-review", VERSION + 2, "2回目の対応"), developer);

        assertThat(finding(id)).containsEntry("status", "IN_REVIEW")
                .containsEntry("resolution", "2回目の対応")
                .containsEntry("version", VERSION + 3);
        assertThat(histories(id)).extracting(row -> row.get("comment"))
                .containsExactly("1回目の対応", "足りない点がある", "2回目の対応");
        assertThat(html(open(id, developer))).contains("1回目の対応", "足りない点がある", "2回目の対応");
    }

    @ParameterizedTest
    @ValueSource(strings = {"request-review", "reject"})
    void 対応内容と理由は空欄と空白だけを拒否する(String action) throws Exception {
        Input input = inputFor(action);

        for (String blank : new String[] {null, "", "   ", "　　", "\r\n\r\n", " 　\t\r\n"}) {
            String html = assertRejected(input.id(), change(input.id(), action, VERSION, blank), input.operator(), 200);
            assertThat(html).contains(input.label() + "を入力してください", "aria-invalid=\"true\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"request-review", "reject"})
    void 対応内容と理由は1001文字を拒否し入力した文章を残す(String action) throws Exception {
        Input input = inputFor(action);

        for (String tooLong : List.of("あ".repeat(1001), "𠮷".repeat(1001), "あ".repeat(1000) + "\r\n")) {
            String html = assertRejected(input.id(), change(input.id(), action, VERSION, tooLong), input.operator(), 200);
            assertThat(html).contains(input.label() + "は1,000文字以内で入力してください",
                    tooLong.strip(), "name=\"version\" value=\"" + VERSION + "\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"request-review", "reject"})
    void 対応内容と理由は1000文字を受け付け改行を1文字と数える(String action) throws Exception {
        for (String sent : List.of("あ".repeat(1000), "𠮷".repeat(1000), "あ".repeat(998) + "\r\nい", " 前後の空白 ")) {
            Input input = inputFor(action);
            assertSucceeded(input.id(), change(input.id(), action, VERSION, sent), input.operator());

            String saved = sent.replace("\r\n", "\n");
            assertThat(histories(input.id()).getFirst()).containsEntry("comment", saved);
            if (action.equals("request-review")) {
                assertThat(finding(input.id())).containsEntry("resolution", saved);
            }
        }
    }

    @Test
    void 古いversionは競合になり同じ操作ができるなら入力欄に文章と最新のversionが出る() throws Exception {
        long id = insertFinding(FindingStatus.IN_PROGRESS, developer);

        String html = assertRejected(id, change(id, "request-review", VERSION - 1, "\n書きかけの<b>文章</b>"), developer, 409);

        // 先頭の改行はブラウザーが1つ取り除くため、1つ多く出す
        assertThat(html).contains(CONFLICT, "前の対応内容", "name=\"comment\"",
                ">\n\n書きかけの&lt;b&gt;文章&lt;/b&gt;</textarea>", "name=\"version\" value=\"" + VERSION + "\"")
                .doesNotContain(UNSENT, "<b>");
        // 最新の内容を確認した後は、そのまま送り直せる
        assertSucceeded(id, change(id, "request-review", VERSION, "書きかけの文章"), developer);
    }

    @Test
    void 競合した後に同じ操作ができないなら読み取り専用の欄に文章が残る() throws Exception {
        long id = insertFinding(FindingStatus.IN_REVIEW, developer);
        assertSucceeded(id, change(id, "approve", VERSION, null), otherApprover);

        String html = assertRejected(id, change(id, "reject", VERSION, "<script>理由</script>"), approver, 409);

        assertThat(html).contains(CONFLICT, ">完了</span>", UNSENT, "readonly",
                "&lt;script&gt;理由&lt;/script&gt;</textarea>")
                .doesNotContain("name=\"comment\"", "name=\"version\"", "<script>");
    }

    @Test
    void 判定はdocsの順番どおりに行う() throws Exception {
        long id = insertFinding(FindingStatus.OPEN, developer);

        // 指摘がない
        for (String missing : List.of("0", "abc")) {
            assertThat(assertRejected(id, post("/findings/" + missing + "/approve")
                    .param("version", "0").with(csrf()), reviewer, 404)).contains("指摘が見つかりません</h1>");
        }
        // 権限がない・競合・状態・入力の誤りが重なる → 権限
        assertRejected(id, change(id, "request-review", VERSION - 1, ""), reviewer, 403);
        // 競合・状態・入力の誤りが重なる → 競合
        assertThat(assertRejected(id, change(id, "request-review", VERSION - 1, ""), developer, 409))
                .contains(CONFLICT).doesNotContain(INVALID_STATUS, "field-error");
        // 状態・入力の誤りが重なる → 状態
        assertThat(assertRejected(id, change(id, "request-review", VERSION, ""), developer, 409))
                .contains(INVALID_STATUS).doesNotContain(CONFLICT, "field-error");
    }

    @Test
    void versionがないか数字でなければ400になる() throws Exception {
        long id = insertFinding(FindingStatus.OPEN, developer);

        assertRejected(id, post("/findings/" + id + "/start").with(csrf()), developer, 400);
        for (String version : List.of("", "abc", "99999999999")) {
            assertRejected(id, post("/findings/" + id + "/start").param("version", version).with(csrf()),
                    developer, 400);
        }
    }

    @Test
    void CSRFトークンがない送信と未ログインの送信は拒否される() throws Exception {
        long id = insertFinding(FindingStatus.OPEN, developer);
        String version = String.valueOf(VERSION);

        assertRejected(id, post("/findings/" + id + "/start").param("version", version), developer, 403);

        for (String action : List.of("start", "request-review", "reject", "approve")) {
            mockMvc.perform(change(id, action, VERSION, "文章"))
                    .andExpect(status().isFound())
                    .andExpect(redirectedUrl("/login"));
        }
        assertThat(finding(id)).containsEntry("status", "OPEN").containsEntry("version", VERSION);
        assertThat(histories(id)).isEmpty();
    }

    @Test
    void 画面から操作者のIDを送ってもログインした人が操作者になる() throws Exception {
        long id = insertFinding(FindingStatus.OPEN, developer);
        String other = String.valueOf(otherDeveloper.getId());

        assertSucceeded(id, change(id, "start", VERSION, null)
                .param("operatorId", other).param("loginUser.id", other).param("assigneeId", other), developer);

        assertThat(histories(id).getFirst()).containsEntry("operator_id", developer.getId());
        assertThat(finding(id)).containsEntry("assignee_id", developer.getId());
    }

    /** 担当が承認者の場合は、次のテストで確かめる。 */
    @ParameterizedTest
    @CsvSource({
            "OPEN,        start,          '',             ''",
            "IN_PROGRESS, request-review, '',             ''",
            "IN_REVIEW,   '',             approve reject, ''",
            "DONE,        '',             '',             ''"})
    void 今の状態と権限でできる操作だけが表示される(FindingStatus status, String forAssignee, String forApprover,
            String forOthers) throws Exception {
        long id = insertFinding(status, developer);

        assertThat(shownActions(id, developer)).isEqualTo(forAssignee);
        assertThat(shownActions(id, approver)).isEqualTo(forApprover);
        assertThat(shownActions(id, otherDeveloper)).isEqualTo(forOthers);
        assertThat(shownActions(id, reviewer)).isEqualTo(forOthers);
    }

    @Test
    void 担当の承認者には確認待ちの操作が表示されない() throws Exception {
        assertThat(shownActions(insertFinding(FindingStatus.OPEN, approver), approver)).isEqualTo("start");
        long inReview = insertFinding(FindingStatus.IN_REVIEW, approver);
        assertThat(shownActions(inReview, approver)).isEmpty();
        assertThat(shownActions(inReview, otherApprover)).isEqualTo("approve reject");
    }

    private record Input(long id, LoginUser operator, String label) {
    }

    private Input inputFor(String action) {
        return action.equals("request-review")
                ? new Input(insertFinding(FindingStatus.IN_PROGRESS, developer), developer, "対応内容")
                : new Input(insertFinding(FindingStatus.IN_REVIEW, developer), approver, "差し戻しの理由");
    }

    private LoginUser insertUser(String name, Role role) {
        return new LoginUser(data.insertUser(name, role.name()), name, "status-test@example.com", "unused", role);
    }

    private long insertFinding(FindingStatus status, LoginUser assignee) {
        long id = data.insertFindingWithText("本文", "前の対応内容", status, assignee.getId(), TODAY);
        jdbcTemplate.update("UPDATE findings SET version = ? WHERE id = ?", VERSION, id);
        sqlSession.clearCache();
        return id;
    }

    private static MockHttpServletRequestBuilder change(long id, String action, int version, String comment) {
        MockHttpServletRequestBuilder request = post("/findings/" + id + "/" + action)
                .param("version", String.valueOf(version)).with(csrf());
        return comment == null ? request : request.param("comment", comment);
    }

    private void assertSucceeded(long id, MockHttpServletRequestBuilder request, LoginUser operator)
            throws Exception {
        mockMvc.perform(request.with(user(operator)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/findings/" + id));
    }

    private void assertAccessDenied(long id, String action, LoginUser operator) throws Exception {
        assertAccessDenied(id, action, VERSION, operator);
    }

    private void assertAccessDenied(long id, String action, int version, LoginUser operator) throws Exception {
        assertThat(assertRejected(id, change(id, action, version, "文章"), operator, 403))
                .contains("この操作はできません</h1>", "この操作を行う権限がありません。");
    }

    /** 拒否され、指摘と履歴のどの列も変わらない。 */
    private String assertRejected(long id, MockHttpServletRequestBuilder request, LoginUser operator,
            int expectedStatus) throws Exception {
        Map<String, Object> findingBefore = finding(id);
        List<Map<String, Object>> historiesBefore = histories(id);

        String html = html(mockMvc.perform(request.with(user(operator))).andExpect(status().is(expectedStatus)));

        assertThat(finding(id)).isEqualTo(findingBefore);
        assertThat(histories(id)).isEqualTo(historiesBefore);
        return html;
    }

    private Map<String, Object> finding(long id) {
        return jdbcTemplate.queryForMap("SELECT * FROM findings WHERE id = ?", id);
    }

    private List<Map<String, Object>> histories(long id) {
        return jdbcTemplate.queryForList("SELECT * FROM finding_histories WHERE finding_id = ? ORDER BY id", id);
    }

    private ResultActions open(long id, LoginUser loginUser) throws Exception {
        return mockMvc.perform(get("/findings/" + id).with(user(loginUser))).andExpect(status().isOk());
    }

    private String shownActions(long id, LoginUser loginUser) throws Exception {
        String html = html(open(id, loginUser));
        List<String> shown = new ArrayList<>();
        for (String action : List.of("start", "request-review", "approve", "reject")) {
            if (html.contains("action=\"/findings/" + id + "/" + action + "\"")) {
                shown.add(action);
            }
        }
        assertThat(html.contains("<h2>操作</h2>")).isEqualTo(!shown.isEmpty());
        return String.join(" ", shown);
    }

    private static String html(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
