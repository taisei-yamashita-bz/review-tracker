package com.example.reviewtracker.domain;

/** 指摘の状態（docs/02）。 */
public enum FindingStatus {
    OPEN("未対応"),
    IN_PROGRESS("対応中"),
    IN_REVIEW("確認待ち"),
    DONE("完了");

    private final String label;

    FindingStatus(String label) {
        this.label = label;
    }

    /** 画面に出す名前 */
    public String getLabel() {
        return label;
    }
}
