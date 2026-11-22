package com.example.csagent.order.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 订单状态流转入参。
 *
 * @param status 目标状态：PAID / SHIPPED / DELIVERED / COMPLETED / REFUNDING，
 *               合法性由状态机判断（非法值 400，不允许的流转 409）
 */
public record OrderStatusRequest(

        @NotBlank(message = "status 不能为空")
        String status
) {
}
