package com.example.reviewtracker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/** ログイン・ログアウトの設定。CSRF対策は標準で有効なため、ここには書かない（無効にしない）。 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // 個別に許可したURL以外は、すべてログインを必須にする
                .authorizeHttpRequests(authorize -> authorize
                        // ログイン画面でも使うため、CSSだけは未ログインでも読める
                        .requestMatchers("/css/**").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .usernameParameter("email")
                        // true：直前に開こうとしたURLに関係なく、必ず指摘一覧へ移す
                        .defaultSuccessUrl("/findings", true)
                        // 失敗の理由を区別しないよう、移り先を1つにする
                        .failureUrl("/login?error")
                        .permitAll())
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        // formLoginのpermitAllは /login?logout を含まないため、ここにも必要
                        .permitAll())
                .build();
    }

    /** パスワードをbcryptでハッシュ化する。先頭に方式名（{bcrypt}）が付く。 */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
