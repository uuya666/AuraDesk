package com.example.csagent.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.example.csagent.order.entity.OrderItem;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品主数据。
 *
 * <p>下单时商品名称与价格会被复制一份到 {@link OrderItem}，
 * 所以之后改价、改名都不会影响历史订单的金额。
 */
@Data
@TableName("product")
public class Product {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** SP + yyyyMMddHHmmss + 3 位随机数 */
    private String productNo;

    private String name;

    private Long categoryId;

    private BigDecimal price;

    private Integer stock;

    /** 计量单位：件 / 台 / 只 / 副 */
    private String unit;

    /** ON_SALE 在售 / OFF_SHELF 已下架 */
    private String status;

    private String description;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
