package com.example.reviewtracker.domain;

import java.time.LocalDateTime;

/** 変更履歴の1行。fromStatusは登録時だけnull。operatedAtは、保存されている値のままのUTC。 */
public record FindingHistory(FindingStatus fromStatus, FindingStatus toStatus, String comment,
        String operatorName, LocalDateTime operatedAt) {
}
