package com.example.reviewtracker.mapper;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.Assignee;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.domain.User;

@Mapper
public interface UserMapper {

    @Select("""
            SELECT id, name, email, password_hash, role
              FROM users
             WHERE email = #{email}
            """)
    Optional<User> findByEmail(String email);

    @Select("""
            <script>
            SELECT id, name
              FROM users
             WHERE role IN
             <foreach collection="roles" item="role" open="(" separator="," close=")">#{role}</foreach>
             ORDER BY id
            </script>
            """)
    List<Assignee> findByRoles(@Param("roles") List<Role> roles);

    @Select("SELECT COUNT(*) FROM users")
    int count();

    @Insert("""
            INSERT INTO users (name, email, password_hash, role)
            VALUES (#{name}, #{email}, #{passwordHash}, #{role})
            """)
    int insert(User user);
}
