package com.example.reviewtracker.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.UserMapper;

/** demoプロファイルで起動し、usersが空のときだけ、架空の利用者を登録する（docs/04）。 */
@Service
@Profile("demo")
@Order(1)
public class DemoUserInitializer implements ApplicationRunner {

    record DemoUser(String name, String email, Role role) {
    }

    static final List<DemoUser> DEMO_USERS = List.of(
            new DemoUser("指摘者A", "reviewer-a@example.com", Role.REVIEWER),
            new DemoUser("担当者A", "developer-a@example.com", Role.DEVELOPER),
            new DemoUser("担当者B", "developer-b@example.com", Role.DEVELOPER),
            new DemoUser("承認者A", "approver-a@example.com", Role.APPROVER),
            new DemoUser("承認者B", "approver-b@example.com", Role.APPROVER));

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final String demoPassword;

    public DemoUserInitializer(UserMapper userMapper, PasswordEncoder passwordEncoder,
            @Value("${DEMO_PASSWORD:}") String demoPassword) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userMapper.count() > 0) {
            return;
        }
        if (!StringUtils.hasText(demoPassword)) {
            throw new IllegalStateException(
                    "架空の利用者を登録できません。環境変数または .env に DEMO_PASSWORD を設定してください");
        }
        for (DemoUser user : DEMO_USERS) {
            userMapper.insert(new User(
                    null, user.name(), user.email(), passwordEncoder.encode(demoPassword), user.role()));
        }
    }
}
