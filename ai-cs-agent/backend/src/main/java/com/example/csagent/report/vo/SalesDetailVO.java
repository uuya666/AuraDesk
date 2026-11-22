package com.example.csagent.report.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 某一天的售货明细（点开汇总行看到的那张表）。
 *
 * @param payTime 支付时间；库里为空时这里为 null，前端改用 createdAt 展示并标注「未支付」
 */
public record SalesDetailVO(
        String orderNo,
        String customerName,
        String productName,
        long quantity,
        BigDecimal amount,
        String status,
        String statusText,
        LocalDateTime payTime,
        LocalDateTime createdAt) {
}
