package com.example.reviewtracker.domain;

/** 一覧の絞り込み条件。指定しない条件はnull。 */
public record FindingFilter(FindingStatus status, Long assigneeId, Severity severity) {
}
