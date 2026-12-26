package com.example.reviewtracker.service;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

import com.example.reviewtracker.domain.Role;

/**
 * ログイン中の利用者。
 * 操作者のIDは画面から受け取らず、必ずここから取る。
 */
public class LoginUser extends User {

    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String name;
    private final Role role;

    public LoginUser(Long id, String name, String email, String passwordHash, Role role) {
        // Spring Securityでは、役割を「ROLE_」で始まる権限として表す
        super(email, passwordHash, AuthorityUtils.createAuthorityList("ROLE_" + role.name()));
        this.id = id;
        this.name = name;
        this.role = role;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Role getRole() {
        return role;
    }
}
