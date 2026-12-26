package com.example.reviewtracker.service;

/** 今の状態ではできない操作が送られた。 */
public class InvalidStatusException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidStatusException() {
        super("今の状態ではこの操作はできません。最新の内容を確認してください");
    }
}
