package com.example.csagent.common;

/**
 * 分页参数的统一兜底：页码最小 1，每页条数默认 10、上限 100。
 */
public final class PageParams {

    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_SIZE = 100;

    private PageParams() {
    }

    public static int pageNum(int pageNum) {
        return Math.max(pageNum, 1);
    }

    public static int pageSize(int pageSize) {
        return pageSize <= 0 ? DEFAULT_SIZE : Math.min(pageSize, MAX_SIZE);
    }
}
