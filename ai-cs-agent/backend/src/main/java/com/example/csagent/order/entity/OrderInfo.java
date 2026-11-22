package com.example.csagent.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单（含物流信息）。类名故意不叫 Order，避免与 Spring 的注解同名混淆。
 *
 * <p>商品明细存在 order_item 表里，这里只放"摘要"：
 * product_name 是主商品名，amount 是实付金额。
 * 明细通过下面两个瞬态字段按需填充（列表填件数、详情填明细行），
 * 所以 AI 工具那边读 productName / amount 的老逻辑完全不受影响。
 */
@Data
@TableName("orders")
public class OrderInfo {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String orderNo;

    private Long customerId;

    private String productName;

    private BigDecimal amount;

    /** PAID / SHIPPED / DELIVERED / COMPLETED / REFUNDING */
    private String status;

    private LocalDateTime payTime;

    private String logisticsCompany;

    private String trackingNo;

    /** PENDING / IN_TRANSIT / DELIVERED / RETURNING */
    private String logisticsStatus;

    private String logisticsInfo;

    private LocalDateTime createdAt;

    /** 明细行，仅详情接口填充。NON_NULL 保证列表响应里不会多出 "items": null */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<OrderItem> items;

    /** 件数合计（Σ quantity），仅分页列表填充 */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer totalQuantity;
}
