package com.example.reviewtracker.service;

/** 指定された番号の指摘がない。 */
public class FindingNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public FindingNotFoundException(long id) {
        super("指摘が見つかりません：" + id);
    }
}
