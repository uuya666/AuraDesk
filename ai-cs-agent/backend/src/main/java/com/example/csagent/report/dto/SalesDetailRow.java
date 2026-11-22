package com.example.csagent.report.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 明细行（报表下钻与导出共用） */
@Data
public class SalesDetailRow {

    private String orderNo;

    private String customerName;

    private String productName;

    /** 件数 Σ order_item.quantity，没有明细时为 0 */
    private Long quantity;

    private BigDecimal amount;

    private String status;

    private LocalDateTime payTime;

    private LocalDateTime createdAt;
}
