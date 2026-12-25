package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.UserMapper;
import com.example.reviewtracker.service.DemoUserInitializer;

/**
 * 架空の利用者の登録。
 * 行の削除も登録も、@Transactional により各テストの終わりに取り消される。
 * demoプロファイルを有効にすると、起動時の登録が取り消されずに残るため、直接作って動かす。
 */
@SpringBootTest
@Transactional
class DemoUserInitializerTest {

    private static final String PASSWORD = "demo-test-password";

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void usersを空にする() {
        jdbcTemplate.update("DELETE FROM finding_histories");
        jdbcTemplate.update("DELETE FROM findings");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void usersが空なら指摘者1人と担当者2人と承認者2人を登録する() {
        runWith(PASSWORD);

        List<String> roles = jdbcTemplate.queryForList("SELECT role FROM users", String.class);
        assertThat(roles).containsExactlyInAnyOrder(
                "REVIEWER", "DEVELOPER", "DEVELOPER", "APPROVER", "APPROVER");
    }

    @Test
    void パスワードはハッシュ化して保存される() {
        runWith(PASSWORD);

        List<String> hashes = jdbcTemplate.queryForList("SELECT password_hash FROM users", String.class);
        assertThat(hashes).hasSize(5).allSatisfy(hash -> {
            assertThat(hash).startsWith("{bcrypt}").doesNotContain(PASSWORD);
            assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        });
    }

    @Test
    void 利用者が1人でもいれば登録しない() {
        userMapper.insert(new User(null, "既存の利用者", "existing@example.com",
                passwordEncoder.encode(PASSWORD), Role.REVIEWER));

        runWith(PASSWORD);

        List<String> emails = jdbcTemplate.queryForList("SELECT email FROM users", String.class);
        assertThat(emails).containsExactly("existing@example.com");
    }

    @Test
    void DEMO_PASSWORDが空なら登録せずに失敗する() {
        assertThatThrownBy(() -> runWith(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEMO_PASSWORD");

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
    }

    private void runWith(String demoPassword) {
        new DemoUserInitializer(userMapper, passwordEncoder, demoPassword)
                .run(new DefaultApplicationArguments());
    }
}
