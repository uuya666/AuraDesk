package com.example.csagent.report.vo;

import java.time.LocalDate;
import java.util.List;

/**
 * 每日售货报表：区间 + 小计 + 每天一行。
 *
 * <p>没有售货的日子也会返回一行 0，前端表格不会忽长忽短，导出的 Excel 也便于看出来「哪天没开张」。
 */
public record SalesReportVO(
        LocalDate startDate,
        LocalDate endDate,
        SalesTotalsVO totals,
        List<DailySalesVO> rows) {
}
