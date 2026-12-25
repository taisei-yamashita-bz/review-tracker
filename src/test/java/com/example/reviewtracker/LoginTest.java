package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.UserMapper;

/**
 * F-01 ログイン・ログアウト。
 * 登録した利用者は、@Transactional により各テストの終わりに取り消される。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginTest {

    private static final String EMAIL = "login-test@example.com";
    private static final String PASSWORD = "correct-password";
    private static final String FAILURE_MESSAGE = "メールアドレスまたはパスワードが違います";
    private static final String LOGOUT_MESSAGE = "ログアウトしました";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void 利用者を登録する() {
        userMapper.insert(new User(
                null, "テスト利用者", EMAIL, passwordEncoder.encode(PASSWORD), Role.REVIEWER));
    }

    @Test
    void 正しい情報でログインすると指摘一覧に氏名とログアウトボタンが出る() throws Exception {
        MockHttpSession session = loginSuccessfully();

        mockMvc.perform(get("/findings").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("テスト利用者")))
                .andExpect(content().string(containsString("action=\"/logout\" method=\"post\"")))
                .andExpect(content().string(containsString("ログアウト</button>")));
    }

    @Test
    void パスワード違いと存在しないメールで同じメッセージが出る() throws Exception {
        assertLoginFails(EMAIL, "wrong-password");
        assertLoginFails("nobody@example.com", PASSWORD);
    }

    @Test
    void 最初に開いたログイン画面にはメッセージが出ない() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(FAILURE_MESSAGE))))
                .andExpect(content().string(not(containsString(LOGOUT_MESSAGE))));
    }

    @Test
    void 未ログインで指摘一覧を開くとログイン画面へ移る() throws Exception {
        assertRedirectedToLogin(mockMvc.perform(get("/findings")));
    }

    @Test
    void ログアウトするとメッセージが出て指摘一覧を開けなくなる() throws Exception {
        MockHttpSession session = loginSuccessfully();

        mockMvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(unauthenticated());

        assertThat(session.isInvalid()).isTrue();
        assertRedirectedToLogin(mockMvc.perform(get("/findings").session(session)));

        mockMvc.perform(get("/login?logout"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(LOGOUT_MESSAGE)));
    }

    @Test
    void CSRFトークンがないログインは拒否される() throws Exception {
        mockMvc.perform(post("/login").param("email", EMAIL).param("password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(unauthenticated());
    }

    @Test
    void CSRFトークンがないログアウトは拒否されログイン状態が続く() throws Exception {
        MockHttpSession session = loginSuccessfully();

        mockMvc.perform(post("/logout").session(session))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/findings").session(session))
                .andExpect(status().isOk());
    }

    private MockHttpSession loginSuccessfully() throws Exception {
        return (MockHttpSession) login(EMAIL, PASSWORD)
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/findings"))
                .andExpect(authenticated())
                .andReturn().getRequest().getSession(false);
    }

    private void assertLoginFails(String email, String password) throws Exception {
        login(email, password)
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());

        mockMvc.perform(get("/login?error"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(FAILURE_MESSAGE)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/login")
                .param("email", email)
                .param("password", password)
                .with(csrf()));
    }

    private void assertRedirectedToLogin(ResultActions result) throws Exception {
        result.andExpect(status().isFound())
                .andExpect(redirectedUrl("/login"));
    }
}
