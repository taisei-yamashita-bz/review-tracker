package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.junit.jupiter.params.provider.EnumSource;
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

/** F-02 指摘一覧の画面。 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FindingListTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final String EMPTY_MESSAGE = "該当する指摘はありません";
    private static final LoginUser LOGIN_USER =
            new LoginUser(1L, "ログイン中の人", "list-test@example.com", "unused", Role.REVIEWER);

    @TestBean
    private Clock clock;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneId.of("Asia/Tokyo"));
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private SqlSession sqlSession;

    private FindingTestData data;
    private long developer;

    @BeforeEach
    void データを空にして担当者を登録する() {
        data = new FindingTestData(jdbcTemplate, sqlSession);
        data.clear();
        developer = data.insertUser("担当の人", "DEVELOPER");
    }

    @Test
    void 設計書の7項目と期限切れが表示される() throws Exception {
        long id = data.insertFinding("3.2 入力チェック", Severity.HIGH, FindingStatus.IN_PROGRESS, developer,
                TODAY.minusDays(1));

        String row = tableBody(open("/findings"));
        assertThat(row).contains(">" + id + "</td>", "テスト用設計書", "第2.0版", "3.2 入力チェック",
                ">高</span>", ">対応中</span>", "担当の人", "2026/06/14", "期限切れ", "class=\"overdue\"");
    }

    @Test
    void 該当箇所から詳細画面へ移れる() throws Exception {
        long id = data.insertFinding("3.2 入力チェック", Severity.HIGH, FindingStatus.OPEN, developer, TODAY);

        assertThat(tableBody(open("/findings")))
                .contains("<a href=\"/findings/" + id + "\">3.2 入力チェック</a>");
    }

    @Test
    void 今日が期限のものと完了したものには期限切れと出ない() throws Exception {
        data.insertFinding("今日が期限", Severity.LOW, FindingStatus.OPEN, developer, TODAY);
        data.insertFinding("昨日までに完了", Severity.LOW, FindingStatus.DONE, developer, TODAY.minusDays(1));

        assertThat(tableBody(open("/findings")))
                .contains("今日が期限", "昨日までに完了")
                .doesNotContain("期限切れ", "overdue");
    }

    @Test
    void 絞り込みの条件はページのリンクと選択欄に残る() throws Exception {
        for (int i = 0; i < 41; i++) {
            data.insertFinding("箇所", Severity.HIGH, FindingStatus.OPEN, developer, TODAY);
        }
        String condition = "/findings?status=OPEN&assigneeId=" + developer + "&severity=HIGH&page=";

        String html = open(condition + "2");

        assertThat(html).contains("2 / 3ページ（全41件）");
        assertThat(html.replace("&amp;", "&"))
                .contains("href=\"" + condition + "1\"", "href=\"" + condition + "3\"");
        assertThat(html).containsPattern("<option value=\"OPEN\"\\s+selected=\"selected\"")
                .containsPattern("<option value=\"" + developer + "\"\\s+selected=\"selected\"")
                .containsPattern("<option value=\"HIGH\"\\s+selected=\"selected\"");
    }

    @Test
    void 指定していない条件はページのリンクに付かない() throws Exception {
        for (int i = 0; i < 21; i++) {
            data.insertFinding("箇所", Severity.HIGH, FindingStatus.OPEN, developer, TODAY);
        }

        // 「すべて」を選んで絞り込むと、空の値が送られる
        assertThat(open("/findings?status=&assigneeId=&severity="))
                .contains("1 / 2ページ（全21件）", "href=\"/findings?page=2\"")
                .doesNotContain("前へ");
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void 登録ボタンは指摘者にだけ出る(Role role) throws Exception {
        LoginUser loginUser = new LoginUser(1L, "ログイン中の人", "list-test@example.com", "unused", role);

        String html = mockMvc.perform(get("/findings").with(user(loginUser)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html.contains("href=\"/findings/new\">指摘を登録</a>")).isEqualTo(role == Role.REVIEWER);
    }

    @Test
    void 該当箇所にHTMLのタグを入れても文字として表示される() throws Exception {
        data.insertFinding("<script>alert(1)</script>", Severity.HIGH, FindingStatus.OPEN, developer, TODAY);

        assertThat(open("/findings"))
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>");
    }

    @Test
    void 指摘が0件のときと条件に合わないときはその旨が表示される() throws Exception {
        assertThat(open("/findings")).contains(EMPTY_MESSAGE).doesNotContain("<table");

        data.insertFinding("箇所", Severity.HIGH, FindingStatus.OPEN, developer, TODAY);
        assertThat(open("/findings")).doesNotContain(EMPTY_MESSAGE);
        assertThat(open("/findings?status=DONE")).contains(EMPTY_MESSAGE).doesNotContain("<table");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "status=ABC", "assigneeId=xyz", "severity=ABC", "page=0", "page=-1", "page=abc"})
    void 決められていない条件は400になる(String query) throws Exception {
        mockMvc.perform(get("/findings?" + query).with(user(LOGIN_USER)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 未ログインでもCSSは読めるが条件付きの一覧は開けない() throws Exception {
        mockMvc.perform(get("/css/style.css")).andExpect(status().isOk());
        mockMvc.perform(get("/login"))
                .andExpect(content().string(containsString("href=\"/css/style.css\"")));
        mockMvc.perform(get("/findings?status=OPEN"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login"));
    }

    private String open(String url) throws Exception {
        return mockMvc.perform(get(url).with(user(LOGIN_USER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static String tableBody(String html) {
        return html.substring(html.indexOf("<tbody>"), html.indexOf("</tbody>"));
    }
}
