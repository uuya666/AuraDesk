package com.example.csagent.customer.mapper;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 用户维度的订单聚合结果，只给 {@link CustomerMapper#selectOrderStats()} 用。
 *
 * <p>写成类而不是 record：MyBatis 靠无参构造 + setter 做自动映射，record 得手写构造参数映射。
 */
@Data
public class CustomerOrderStat {

    private Long customerId;

    private Long orderCount;

    private BigDecimal totalAmount;
}
