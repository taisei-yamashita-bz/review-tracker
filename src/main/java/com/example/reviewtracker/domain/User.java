package com.example.reviewtracker.domain;

/** usersテーブルの1行。登録前はidがnull。 */
public record User(Long id, String name, String email, String passwordHash, Role role) {
}
