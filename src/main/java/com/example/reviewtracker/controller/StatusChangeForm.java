package com.example.reviewtracker.controller;

/** 状態の変更で送られる値。操作者はログイン情報から取るため、ここに項目を作らない。 */
public record StatusChangeForm(Integer version, String comment) {
}
