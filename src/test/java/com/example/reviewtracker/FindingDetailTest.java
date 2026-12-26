package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.service.LoginUser;

/** F-04 指摘詳細の画面。 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FindingDetailTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final String NO_RESOLUTION = "対応内容はまだありません";
    private static final LoginUser LOGIN_USER =
            new LoginUser(1L, "ログイン中の人", "detail-test@example.com", "unused", Role.REVIEWER);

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
    void 指摘の項目と最新の対応内容と一覧へのリンクが表示される() throws Exception {
        long id = data.insertFindingWithText("指摘の本文", "最新の対応", FindingStatus.IN_REVIEW, developer, TODAY);
        // ほかの指摘の内容が混ざらないことも確かめる
        data.insertFindingWithText("別の指摘", "別の対応", FindingStatus.OPEN, approver, TODAY);

        String html = open(id);

        assertThat(html).contains(">" + id + "</dd>", "テスト用設計書", "第2.0版", ">箇所</dd>", ">高</span>",
                ">確認待ち</span>", ">登録した人</dd>", ">担当の人</dd>", "2026/06/15", ">指摘の本文</dd>",
                ">最新の対応</dd>", "ログイン中の人", "<a href=\"/findings\">一覧に戻る</a>")
                .doesNotContain("別の", NO_RESOLUTION);
    }

    @Test
    void 履歴が新しい順に並び同じ日時なら後から登録した行が先になる() throws Exception {
        long id = data.insertFindingWithText("本文", "対応した内容", FindingStatus.IN_PROGRESS, developer, TODAY);
        // 登録順に頼っていないことを確かめるため、日時の新しいものから登録する
        data.insertHistory(id, FindingStatus.IN_REVIEW, FindingStatus.IN_PROGRESS, "戻した理由", approver,
                "2026-06-12 01:00:00");
        data.insertHistory(id, FindingStatus.IN_PROGRESS, FindingStatus.IN_REVIEW, "対応した内容", developer,
                "2026-06-11 01:00:00");
        data.insertHistory(id, null, FindingStatus.OPEN, null, approver, "2026-06-10 01:00:00");
        data.insertHistory(id, FindingStatus.OPEN, FindingStatus.IN_PROGRESS, null, developer,
                "2026-06-10 01:00:00");
        long other = data.insertFinding("別の箇所", Severity.LOW, FindingStatus.OPEN, developer, TODAY);
        data.insertHistory(other, null, FindingStatus.OPEN, "別の指摘の履歴", developer, "2026-06-13 01:00:00");

        assertThat(historyRows(open(id))).containsExactly(
                "2026/06/12 10:00|承認の人|確認待ち|対応中|戻した理由",
                "2026/06/11 10:00|担当の人|対応中|確認待ち|対応した内容",
                "2026/06/10 10:00|担当の人|未対応|対応中|－",
                "2026/06/10 10:00|承認の人|登録|未対応|－");
    }

    @Test
    void UTCの15時は日本時間の翌日0時と表示される() throws Exception {
        long id = data.insertFinding("箇所", Severity.HIGH, FindingStatus.IN_PROGRESS, developer, TODAY);
        data.insertHistory(id, null, FindingStatus.OPEN, null, approver, "2026-06-14 14:59:59");
        data.insertHistory(id, FindingStatus.OPEN, FindingStatus.IN_PROGRESS, null, developer,
                "2026-06-14 15:00:00");

        assertThat(historyRows(open(id))).containsExactly(
                "2026/06/15 00:00|担当の人|未対応|対応中|－",
                "2026/06/14 23:59|承認の人|登録|未対応|－");
    }

    @Test
    void 対応内容がまだない指摘も表示できる() throws Exception {
        long id = data.insertFindingWithText("本文", null, FindingStatus.OPEN, developer, TODAY);

        assertThat(open(id)).contains(NO_RESOLUTION);
    }

    @Test
    void 昨日が期限の未完了だけに期限切れと出る() throws Exception {
        long overdue = insert(FindingStatus.OPEN, TODAY.minusDays(1));
        long today = insert(FindingStatus.OPEN, TODAY);
        long done = insert(FindingStatus.DONE, TODAY.minusDays(1));

        assertThat(open(overdue)).contains("期限切れ", "class=\"overdue\"");
        assertThat(open(today)).doesNotContain("期限切れ", "overdue");
        assertThat(open(done)).doesNotContain("期限切れ", "overdue");
    }

    @Test
    void 内容と対応内容と理由の改行が残る() throws Exception {
        long id = data.insertFindingWithText("内容1\n内容2", "対応1\n対応2", FindingStatus.IN_PROGRESS, developer,
                TODAY);
        data.insertHistory(id, FindingStatus.IN_REVIEW, FindingStatus.IN_PROGRESS, "理由1\n理由2", approver,
                "2026-06-12 01:00:00");

        // multilineのCSS（white-space: pre-wrap）が、改行を改行として見せる
        assertThat(open(id)).contains("<dd class=\"multiline\">内容1\n内容2</dd>",
                "<dd class=\"multiline\">対応1\n対応2</dd>", "<td class=\"multiline\">理由1\n理由2</td>");
    }

    @Test
    void 内容と対応内容と理由にHTMLのタグを入れても文字として表示される() throws Exception {
        long id = data.insertFindingWithText("<script>alert('内容')</script>", "<b>対応</b>",
                FindingStatus.IN_PROGRESS, developer, TODAY);
        data.insertHistory(id, FindingStatus.IN_REVIEW, FindingStatus.IN_PROGRESS,
                "<script>alert('理由')</script>", approver, "2026-06-12 01:00:00");

        assertThat(open(id))
                .contains("&lt;script&gt;alert(&#39;内容&#39;)&lt;/script&gt;", "&lt;b&gt;対応&lt;/b&gt;",
                        "&lt;script&gt;alert(&#39;理由&#39;)&lt;/script&gt;")
                .doesNotContain("<script>", "<b>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "9223372036854775807", "9223372036854775808", "abc"})
    void 存在しない番号と数字でない番号は404になり案内と一覧へのリンクが出る(String id) throws Exception {
        String html = mockMvc.perform(get("/findings/" + id).with(user(LOGIN_USER)))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html).contains("指摘が見つかりません</h1>", "<a href=\"/findings\">一覧に戻る</a>",
                "ログイン中の人");
    }

    @Test
    void 未ログインなら番号があってもなくてもログイン画面へ移る() throws Exception {
        long id = insert(FindingStatus.OPEN, TODAY);

        for (String path : new String[] {"/findings/" + id, "/findings/0", "/findings/abc"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isFound())
                    .andExpect(redirectedUrl("/login"));
        }
    }

    private long insert(FindingStatus status, LocalDate dueDate) {
        return data.insertFinding("箇所", Severity.MEDIUM, status, developer, dueDate);
    }

    private String open(long id) throws Exception {
        return mockMvc.perform(get("/findings/" + id).with(user(LOGIN_USER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 履歴の各行を、列を「|」でつないだ文字列にする。 */
    private static String[] historyRows(String html) {
        String body = html.substring(html.indexOf("<tbody>") + "<tbody>".length(), html.indexOf("</tbody>"));
        return body.replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("</td>\\s*<td[^>]*>", "|")
                .replaceAll("</?t[rd][^>]*>", "")
                .strip().split("\\s*\\n\\s*");
    }
}
