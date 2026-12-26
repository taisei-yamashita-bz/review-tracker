package com.example.reviewtracker.service;

import java.util.List;

/** 登録または状態の変更の入力に誤りがある。誤りのある項目を、すべてまとめて持つ。 */
public class InvalidFindingException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** fieldは、登録ならNewFindingの項目名、状態の変更ならcomment。 */
    public record InputError(String field, String message) {
    }

    private final transient List<InputError> errors;

    public InvalidFindingException(List<InputError> errors) {
        super("指摘の入力に誤りがあります");
        this.errors = List.copyOf(errors);
    }

    public List<InputError> getErrors() {
        return errors;
    }
}
