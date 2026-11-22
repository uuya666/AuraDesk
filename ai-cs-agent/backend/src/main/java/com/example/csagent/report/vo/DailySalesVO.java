package com.example.csagent.report.vo;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 售货汇总行（按天，或按周/月/年聚合后的一行）。
 *
 * @param date          周期起始日期（天=当天，周=周一，月=1 号，年=1 月 1 号）
 * @param label         展示标签；天粒度与 date 同格式（yyyy-MM-dd），周/月/年用更短的周期标识
 * @param orderCount    售货单数（含退款中的单）
 * @param quantity      售货件数
 * @param amount        销售额（含退款中的单）
 * @param refundAmount  退款中的金额
 * @param netAmount     净销售额 = amount - refundAmount
 * @param customerCount 涉及客户数（周期内去重）
 */
public record DailySalesVO(
        LocalDate date,
        String label,
        long orderCount,
        long quantity,
        BigDecimal amount,
        BigDecimal refundAmount,
        BigDecimal netAmount,
        long customerCount) {
}
