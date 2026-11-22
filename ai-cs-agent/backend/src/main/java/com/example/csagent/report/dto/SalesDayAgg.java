package com.example.csagent.report.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 按天聚合的原始行（SQL 直接映射用）。
 *
 * <p>件数要 join 明细表，跟金额不是同一条 SQL，所以拆成两个聚合对象，
 * 在 service 里按日期合并，避免一条 SQL 里 join 后金额被乘上件数。
 */
@Data
public class SalesDayAgg {

    /** 归属日期：优先支付时间，没有支付时间用下单时间 */
    private LocalDate day;

    /** 售货单数（含退款中的单） */
    private Long orderCount;

    /** 涉及客户数 */
    private Long customerCount;

    /** 销售额（含退款中的单，净额要再减 refundAmount） */
    private BigDecimal amount;

    /** 退款中的金额 */
    private BigDecimal refundAmount;
}
