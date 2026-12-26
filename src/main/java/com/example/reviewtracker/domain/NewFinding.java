package com.example.reviewtracker.domain;

import java.time.LocalDate;

/** 登録する指摘の入力値。選ばれていない項目はnull。指摘者は入力ではないため、ここに含めない。 */
public record NewFinding(Long documentId, String location, String content, Severity severity,
        Long assigneeId, LocalDate dueDate) {
}
