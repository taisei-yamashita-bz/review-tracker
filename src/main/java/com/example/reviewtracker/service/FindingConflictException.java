package com.example.reviewtracker.service;

/** 画面を開いた後に、指摘が更新されている。自分の2回押しでも起きる。 */
public class FindingConflictException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public FindingConflictException() {
        super("画面を開いた後に、この指摘が更新されました。最新の内容を確認してください");
    }
}
