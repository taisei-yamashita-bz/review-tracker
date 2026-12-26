package com.example.reviewtracker.domain;

/** 指摘の重要度。 */
public enum Severity {
    HIGH("高"),
    MEDIUM("中"),
    LOW("低");

    private final String label;

    Severity(String label) {
        this.label = label;
    }

    /** 画面に出す名前 */
    public String getLabel() {
        return label;
    }
}
