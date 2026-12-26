package com.example.reviewtracker.service;

import java.time.LocalDateTime;
import java.util.List;

import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingHistory;

/** 詳細画面の1件分。historiesは新しい順。availableActionsは、今の状態とログインした人の権限でできる操作。 */
public record FindingDetailView(FindingDetail finding, boolean overdue, List<HistoryRow> histories,
        List<FindingAction> availableActions) {

    public boolean can(FindingAction action) {
        return availableActions.contains(action);
    }

    /** 変更履歴の1行。operatedAtは日本時間に直した日時。 */
    public record HistoryRow(FindingHistory history, LocalDateTime operatedAt) {
    }
}
