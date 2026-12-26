package com.example.reviewtracker.domain;

import java.time.LocalDate;

/** 一覧に出す指摘。設計書と担当者は、名前まで取得しておく。 */
public record FindingSummary(Long id, String documentName, String documentEdition, String location,
        Severity severity, FindingStatus status, String assigneeName, LocalDate dueDate) {
}
