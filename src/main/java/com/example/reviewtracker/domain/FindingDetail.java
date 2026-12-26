package com.example.reviewtracker.domain;

import java.time.LocalDate;

/** 詳細に出す指摘。設計書と利用者は、名前まで取得しておく。resolutionは、確認依頼の前ならnull。 */
public record FindingDetail(Long id, String documentName, String documentEdition, String location,
        String content, Severity severity, FindingStatus status, String reporterName, long assigneeId,
        String assigneeName, LocalDate dueDate, String resolution, int version) {
}
