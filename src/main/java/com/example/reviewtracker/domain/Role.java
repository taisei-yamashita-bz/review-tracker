package com.example.reviewtracker.domain;

/** 利用者の役割。1人が持つ役割は1つ（docs/02）。 */
public enum Role {
    /** 指摘者 */
    REVIEWER,
    /** 担当者 */
    DEVELOPER,
    /** 承認者 */
    APPROVER
}
