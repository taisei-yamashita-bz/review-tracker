package com.example.reviewtracker.service;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Role;

/**
 * 指摘の状態を変える操作。docs/02の表のT-02〜T-05と、1行ずつ対応する。
 * 画面に出す操作の選別と、サーバー側の拒否の両方で使い、2つがずれないようにする。
 */
public enum FindingAction {
    /** T-02 着手 */
    START(FindingStatus.OPEN, FindingStatus.IN_PROGRESS, Operator.ASSIGNEE, null),
    /** T-03 確認依頼 */
    REQUEST_REVIEW(FindingStatus.IN_PROGRESS, FindingStatus.IN_REVIEW, Operator.ASSIGNEE, "対応内容"),
    /** T-04 差し戻し */
    REJECT(FindingStatus.IN_REVIEW, FindingStatus.IN_PROGRESS, Operator.OTHER_APPROVER, "差し戻しの理由"),
    /** T-05 承認 */
    APPROVE(FindingStatus.IN_REVIEW, FindingStatus.DONE, Operator.OTHER_APPROVER, null);

    /** 操作できる人 */
    private enum Operator {
        /** その指摘の担当に選ばれた人。役割は問わない */
        ASSIGNEE,
        /** 役割が承認者で、その指摘の担当ではない人 */
        OTHER_APPROVER
    }

    private final FindingStatus from;
    private final FindingStatus to;
    private final Operator operator;
    private final String commentLabel;

    FindingAction(FindingStatus from, FindingStatus to, Operator operator, String commentLabel) {
        this.from = from;
        this.to = to;
        this.operator = operator;
        this.commentLabel = commentLabel;
    }

    boolean isPermitted(LoginUser loginUser, long assigneeId) {
        boolean assigned = loginUser.getId() == assigneeId;
        return switch (operator) {
            case ASSIGNEE -> assigned;
            case OTHER_APPROVER -> loginUser.getRole() == Role.APPROVER && !assigned;
        };
    }

    boolean isAvailableIn(FindingStatus status) {
        return status == from;
    }

    FindingStatus getTo() {
        return to;
    }

    /** 必須の入力の名前。入力がない操作ではnull。 */
    String getCommentLabel() {
        return commentLabel;
    }

    /** 文章の入力が必要な操作か。 */
    public boolean requiresComment() {
        return commentLabel != null;
    }
}
