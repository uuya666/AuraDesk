package com.example.csagent.report.vo;

import java.math.BigDecimal;

/**
 * 日期区间内的小计，给页面顶部统计卡与导出表尾用。
 *
 * @param days 区间天数（含首尾）
 */
public record SalesTotalsVO(
        long orderCount,
        long quantity,
        BigDecimal amount,
        BigDecimal refundAmount,
        BigDecimal netAmount,
        long customerCount,
        int days) {
}
