package com.example.csagent.report.dto;

import lombok.Data;

import java.time.LocalDate;

/** 按天聚合的件数（Σ order_item.quantity） */
@Data
public class SalesQtyAgg {

    private LocalDate day;

    private Long quantity;
}
