package com.example.csagent.common;

import java.util.List;

/**
 * 分页结果。
 *
 * @param list     当前页数据
 * @param total    总记录数
 * @param pageNum  当前页码（从 1 开始）
 * @param pageSize 每页条数
 * @param pages    总页数
 */
public record PageResult<T>(List<T> list, long total, long pageNum, long pageSize, long pages) {

    public static <T> PageResult<T> of(List<T> list, long total, long pageNum, long pageSize) {
        long pages = pageSize <= 0 ? 0 : (total + pageSize - 1) / pageSize;
        return new PageResult<>(list, total, pageNum, pageSize, pages);
    }
}
