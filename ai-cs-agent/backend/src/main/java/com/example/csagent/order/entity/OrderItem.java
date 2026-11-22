package com.example.csagent.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单明细，一条记录 = 订单里的一行商品。
 *
 * <p>product_name / price 是下单那一刻的快照：商品后来改名改价，
 * 历史订单展示的仍然是当时买的东西和当时的价格。
 * 这与工单表冗余 customer_name 是同一个思路。
 */
@Data
@TableName("order_item")
public class OrderItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** orders.id */
    private Long orderId;

    /** product.id */
    private Long productId;

    /** 商品名称快照 */
    private String productName;

    /** 下单时单价快照 */
    private BigDecimal price;

    private Integer quantity;

    /** 行小计 = price × quantity */
    private BigDecimal subtotal;

    private LocalDateTime createdAt;
}
