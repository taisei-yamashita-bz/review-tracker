package com.example.reviewtracker.service;

import java.util.List;

import com.example.reviewtracker.domain.FindingSummary;

/** 一覧の1ページ分。pageは1から数える。 */
public record FindingPage(List<Row> rows, int totalCount, int page, int totalPages) {

    /** 一覧の1行。 */
    public record Row(FindingSummary finding, boolean overdue) {
    }

    public boolean hasPrevious() {
        return page > 1;
    }

    public boolean hasNext() {
        return page < totalPages;
    }
}
