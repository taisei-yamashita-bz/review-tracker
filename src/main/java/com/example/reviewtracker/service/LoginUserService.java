package com.example.reviewtracker.service;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.example.reviewtracker.mapper.UserMapper;

/** メールアドレスから利用者を探す。パスワードの照合はSpring Securityが行う。 */
@Service
public class LoginUserService implements UserDetailsService {

    private final UserMapper userMapper;

    public LoginUserService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return userMapper.findByEmail(email)
                .map(user -> new LoginUser(
                        user.id(), user.name(), user.email(), user.passwordHash(), user.role()))
                .orElseThrow(() -> new UsernameNotFoundException("利用者が見つかりません"));
    }
}
