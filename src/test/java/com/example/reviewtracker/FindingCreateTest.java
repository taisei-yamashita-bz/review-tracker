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
import java.util.List;
import java.util.Map;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.service.LoginUser;

/** F-03 指摘登録。画面からの送信が、データベースにどう残るかまで確かめる。 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FindingCreateTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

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

    private long documentId;
    private long reviewer;
    private long otherReviewer;
    private long developer;
    private long approver;
    /** 正しい入力。各テストで、確かめたい項目だけを変える。 */
    private MultiValueMap<String, String> input;

    @BeforeEach
    void データを空にして選択肢と正しい入力を用意する() {
        FindingTestData data = new FindingTestData(jdbcTemplate, sqlSession);
        data.clear();
        reviewer = data.insertUser("指摘の人", "REVIEWER");
        otherReviewer = data.insertUser("別の指摘の人", "REVIEWER");
        developer = data.insertUser("担当の人", "DEVELOPER");
        approver = data.insertUser("承認の人", "APPROVER");
        jdbcTemplate.update("INSERT INTO documents (name, edition) VALUES ('テスト用設計書', '第2.0版')");
        documentId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        input = new LinkedMultiValueMap<>();
        input.set("documentId", String.valueOf(documentId));
        input.set("location", "3.2 入力チェック");
        input.set("content", "指摘の本文");
        input.set("severity", "HIGH");
        input.set("assigneeId", String.valueOf(developer));
        input.set("dueDate", TODAY.plusDays(7).toString());
    }

    @Test
    void 正しい入力で指摘と履歴が1行ずつ増え未対応になり詳細画面へ移る() throws Exception {
        long id = assertCreated();

        Map<String, Object> finding = onlyFinding();
        assertThat(finding).containsEntry("document_id", documentId)
                .containsEntry("location", "3.2 入力チェック")
                .containsEntry("content", "指摘の本文")
                .containsEntry("severity", "HIGH")
                .containsEntry("status", "OPEN")
                .containsEntry("reporter_id", reviewer)
                .containsEntry("assignee_id", developer)
                .containsEntry("resolution", null)
                .containsEntry("version", 0);
        assertThat(finding.get("due_date")).hasToString("2026-06-22");

        Map<String, Object> history = jdbcTemplate.queryForMap("SELECT * FROM finding_histories");
        assertThat(history).containsEntry("finding_id", id)
                .containsEntry("from_status", null)
                .containsEntry("to_status", "OPEN")
                .containsEntry("comment", null)
                .containsEntry("operator_id", reviewer);

        // 日時はUTCで保存する。時間帯の変換が入らないよう、文字列にして比べる
        assertThat(jdbcTemplate.queryForMap("""
                SELECT CAST(f.created_at AS CHAR) AS created_at, CAST(f.updated_at AS CHAR) AS updated_at,
                       CAST(h.operated_at AS CHAR) AS operated_at
                  FROM findings f JOIN finding_histories h ON h.finding_id = f.id
                """).values()).containsOnly("2026-06-14 15:30:00.000000");

        String detail = html(mockMvc.perform(get("/findings/" + id).with(user(loginAs(Role.REVIEWER))))
                .andExpect(status().isOk()));
        assertThat(detail).contains("3.2 入力チェック", "指摘の本文", ">未対応</span>", ">指摘の人</dd>",
                "2026/06/15 00:30");
    }

    @Test
    void 指摘者が開くと空の入力欄と選択肢が出て担当に指摘者は出ない() throws Exception {
        String html = html(mockMvc.perform(get("/findings/new").with(user(loginAs(Role.REVIEWER))))
                .andExpect(status().isOk()));

        assertThat(html).contains("テスト用設計書 第2.0版", ">高</option>", ">中</option>", ">低</option>",
                "value=\"" + developer + "\">担当の人</option>", "value=\"" + approver + "\">承認の人</option>",
                "name=\"_csrf\"")
                .doesNotContain("指摘の人</option>", "selected", "field-error", "aria-invalid", "aria-describedby");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"DEVELOPER", "APPROVER"})
    void 指摘者以外は開いても直接送信しても403になり案内が出る(Role role) throws Exception {
        assertAccessDenied(get("/findings/new"), role);
        assertAccessDenied(post("/findings").params(input).with(csrf()), role);
        // 入力に誤りがあっても、権限の判定を先にする（docs/02）
        assertAccessDenied(post("/findings").with(csrf()), role);
        assertThat(count("findings")).isZero();
        assertThat(count("finding_histories")).isZero();
    }

    @Test
    void 未ログインなら開いても直接送信してもログイン画面へ移る() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                get("/findings/new"), post("/findings").params(input).with(csrf()))) {
            mockMvc.perform(request)
                    .andExpect(status().isFound())
                    .andExpect(redirectedUrl("/login"));
        }
        assertThat(count("findings")).isZero();
    }

    @Test
    void CSRFトークンがない送信は拒否される() throws Exception {
        mockMvc.perform(post("/findings").params(input).with(user(loginAs(Role.REVIEWER))))
                .andExpect(status().isForbidden());
        assertThat(count("findings")).isZero();
    }

    @Test
    void 画面にない指摘者IDを送ってもログインした人が指摘者になる() throws Exception {
        for (String name : List.of("reporterId", "reporter_id", "operatorId", "loginUser.id", "id")) {
            input.set(name, String.valueOf(otherReviewer));
        }
        input.set("status", "DONE");

        assertCreated();

        assertThat(onlyFinding()).containsEntry("reporter_id", reviewer).containsEntry("status", "OPEN");
        assertThat(jdbcTemplate.queryForObject("SELECT operator_id FROM finding_histories", Long.class))
                .isEqualTo(reviewer);
    }

    @Test
    void 承認者も担当に選べる() throws Exception {
        input.set("assigneeId", String.valueOf(approver));

        assertCreated();

        assertThat(onlyFinding()).containsEntry("assignee_id", approver);
    }

    @Test
    void 指摘者の役割の人を担当に指定すると拒否される() throws Exception {
        for (long id : List.of(reviewer, otherReviewer)) {
            input.set("assigneeId", String.valueOf(id));
            assertRejected("assigneeId", "担当を選択肢から選んでください");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "documentId, 0, 設計書を選択肢から選んでください",
            "documentId, abc, 設計書を選択肢から選んでください",
            "severity, URGENT, 重要度を選択肢から選んでください",
            "assigneeId, 0, 担当を選択肢から選んでください",
            "assigneeId, abc, 担当を選択肢から選んでください",
            "dueDate, abc, 期限を正しい日付で入力してください",
            "dueDate, 2026-02-30, 期限を正しい日付で入力してください"})
    void 選択肢にない値と日付でない期限は拒否される(String field, String value, String message) throws Exception {
        input.set(field, value);
        assertRejected(field, message);
    }

    @ParameterizedTest
    @CsvSource({
            "documentId, 設計書を選択肢から選んでください",
            "location, 該当箇所を入力してください",
            "content, 内容を入力してください",
            "severity, 重要度を選択肢から選んでください",
            "assigneeId, 担当を選択肢から選んでください",
            "dueDate, 期限を入力してください"})
    void 必須項目が空欄でも項目ごと送られなくても拒否される(String field, String message) throws Exception {
        input.set(field, "");
        assertRejected(field, message);
        input.remove(field);
        assertRejected(field, message);
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "\u3000\u3000", "\r\n", " \t\u3000\r\n"})
    void 文章が空白だけなら拒否される(String blank) throws Exception {
        String location = input.getFirst("location");
        input.set("location", blank);
        assertRejected("location", "該当箇所を入力してください");

        input.set("location", location);
        input.set("content", blank);
        assertRejected("content", "内容を入力してください");
    }

    @ParameterizedTest
    @CsvSource({"location, 100, 該当箇所は100文字以内で入力してください",
            "content, 2000, '内容は2,000文字以内で入力してください'"})
    void 文字数は上限ちょうどを受け付け1文字超えると拒否する(String field, int max, String message)
            throws Exception {
        // 「𠮷」はJavaのlength()では2だが、1文字と数える
        for (String character : List.of("あ", "𠮷")) {
            input.set(field, character.repeat(max + 1));
            assertRejected(field, message);

            input.set(field, character.repeat(max));
            assertCreated();
            assertThat(onlyFinding()).containsEntry(field, character.repeat(max));
            jdbcTemplate.update("DELETE FROM finding_histories");
            jdbcTemplate.update("DELETE FROM findings");
        }
    }

    @Test
    void 改行は1文字と数えて保存する() throws Exception {
        input.set("content", "あ".repeat(1999) + "\r\n" + "い");
        assertRejected("content", "内容は2,000文字以内で入力してください");

        input.set("content", "あ".repeat(1998) + "\r\n" + "い");
        assertCreated();
        assertThat(onlyFinding()).containsEntry("content", "あ".repeat(1998) + "\nい");
    }

    @Test
    void 文章の前後の空白は取り除かずに保存する() throws Exception {
        input.set("location", " 箇所 ");
        input.set("content", "\u3000字下げした本文\r\n");

        assertCreated();

        assertThat(onlyFinding()).containsEntry("location", " 箇所 ")
                .containsEntry("content", "\u3000字下げした本文\n");
    }

    @Test
    void 期限は今日を受け付け昨日を拒否する() throws Exception {
        input.set("dueDate", "2026-06-14");
        assertRejected("dueDate", "期限は今日以降の日付にしてください");

        input.set("dueDate", "2026-06-15");
        assertCreated();
        assertThat(onlyFinding().get("due_date")).hasToString("2026-06-15");
    }

    @Test
    void 何も入力せずに送ると6項目すべてにメッセージが出る() throws Exception {
        input.clear();

        String html = submitInvalid();

        for (String field : List.of("documentId", "location", "content", "severity", "assigneeId", "dueDate")) {
            assertThat(html).contains("id=\"" + field + "-error\"", "aria-describedby=\"" + field + "-error\"");
        }
    }

    @Test
    void 入力に誤りがあっても入力した内容が残りタグは文字として表示される() throws Exception {
        input.set("location", "<b>箇所</b>");
        input.set("content", "<script>alert(1)</script>");
        input.set("dueDate", "2026-06-14");

        assertThat(submitInvalid())
                .contains("value=\"&lt;b&gt;箇所&lt;/b&gt;\"", "&lt;script&gt;alert(1)&lt;/script&gt;</textarea>",
                        "value=\"2026-06-14\"")
                .containsPattern("<option value=\"" + documentId + "\"\\s+selected=\"selected\"")
                .containsPattern("<option value=\"HIGH\"\\s+selected=\"selected\"")
                .containsPattern("<option value=\"" + developer + "\"\\s+selected=\"selected\"")
                .doesNotContain("<script>", "<b>");
    }

    @Test
    void 内容の先頭の改行は入力し直しの画面でも消えない() throws Exception {
        input.set("content", "\r\n2行目");
        input.set("location", "");

        // ブラウザーはtextareaの開始タグ直後の改行を1つ捨てるため、2つ必要になる
        assertThat(submitInvalid()).containsPattern("<textarea[^>]*>\\r?\\n\\r?\\n2行目</textarea>");
    }

    private LoginUser loginAs(Role role) {
        long id = switch (role) {
            case REVIEWER -> reviewer;
            case DEVELOPER -> developer;
            case APPROVER -> approver;
        };
        return new LoginUser(id, "ログイン中の人", "create-test@example.com", "unused", role);
    }

    private ResultActions submit() throws Exception {
        return mockMvc.perform(post("/findings").params(input).with(csrf()).with(user(loginAs(Role.REVIEWER))));
    }

    private long assertCreated() throws Exception {
        String url = submit().andExpect(status().isFound()).andReturn().getResponse().getRedirectedUrl();
        assertThat(count("findings")).isEqualTo(1);
        assertThat(count("finding_histories")).isEqualTo(1);
        long id = (Long) onlyFinding().get("id");
        assertThat(url).isEqualTo("/findings/" + id);
        return id;
    }

    private String submitInvalid() throws Exception {
        String html = html(submit().andExpect(status().isOk()));
        assertThat(count("findings")).isZero();
        assertThat(count("finding_histories")).isZero();
        return html;
    }

    /** 誤りのある項目にだけ、メッセージが1つ出ることを確かめる。 */
    private void assertRejected(String field, String message) throws Exception {
        String html = submitInvalid();
        assertThat(html).contains("id=\"" + field + "-error\">" + message + "</p>");
        assertThat(html.split("class=\"field-error\"", -1)).hasSize(2);
    }

    private void assertAccessDenied(MockHttpServletRequestBuilder request, Role role) throws Exception {
        String html = html(mockMvc.perform(request.with(user(loginAs(role)))).andExpect(status().isForbidden()));
        assertThat(html).contains("この操作はできません</h1>", "この操作を行う権限がありません。",
                "<a href=\"/findings\">一覧に戻る</a>", "ログイン中の人");
    }

    private Map<String, Object> onlyFinding() {
        return jdbcTemplate.queryForMap("SELECT * FROM findings");
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static String html(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
