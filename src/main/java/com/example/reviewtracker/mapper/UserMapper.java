package com.example.reviewtracker.mapper;

import java.util.Optional;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.User;

@Mapper
public interface UserMapper {

    @Select("""
            SELECT id, name, email, password_hash, role
              FROM users
             WHERE email = #{email}
            """)
    Optional<User> findByEmail(String email);

    @Select("SELECT COUNT(*) FROM users")
    int count();

    @Insert("""
            INSERT INTO users (name, email, password_hash, role)
            VALUES (#{name}, #{email}, #{passwordHash}, #{role})
            """)
    int insert(User user);
}
