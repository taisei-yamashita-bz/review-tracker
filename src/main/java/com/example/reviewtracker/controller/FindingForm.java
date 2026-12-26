package com.example.reviewtracker.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.example.reviewtracker.domain.NewFinding;
import com.example.reviewtracker.domain.Severity;

/** 指摘登録の入力欄。指摘者はログイン情報から取るため、ここに項目を作らない。 */
public class FindingForm {

    private Long documentId;
    private String location;
    private String content;
    private Severity severity;
    private Long assigneeId;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dueDate;

    NewFinding toNewFinding() {
        return new NewFinding(documentId, location, content, severity, assigneeId, dueDate);
    }

    public Long getDocumentId() {
        return documentId;
    }

    public void setDocumentId(Long documentId) {
        this.documentId = documentId;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Severity getSeverity() {
        return severity;
    }

    public void setSeverity(Severity severity) {
        this.severity = severity;
    }

    public Long getAssigneeId() {
        return assigneeId;
    }

    public void setAssigneeId(Long assigneeId) {
        this.assigneeId = assigneeId;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }
}
