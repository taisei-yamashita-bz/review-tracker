package com.example.reviewtracker.service;

import java.time.LocalDateTime;
import java.util.List;

import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingHistory;

/** 詳細画面の1件分。historiesは新しい順。 */
public record FindingDetailView(FindingDetail finding, boolean overdue, List<HistoryRow> histories) {

    /** 変更履歴の1行。operatedAtは日本時間に直した日時。 */
    public record HistoryRow(FindingHistory history, LocalDateTime operatedAt) {
    }
}
