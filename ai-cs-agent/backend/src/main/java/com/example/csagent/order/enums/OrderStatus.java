package com.example.csagent.order.enums;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;

import java.util.List;
import java.util.Map;

/**
 * 订单状态机：允许的流转集中在一张表里，非法流转抛 409。
 */
public enum OrderStatus {

    PAID("已付款"),
    SHIPPED("已发货"),
    DELIVERED("已签收"),
    COMPLETED("已完成"),
    REFUNDING("退款中");

    /** 每个状态允许流转到的下一批状态 */
    private static final Map<OrderStatus, List<OrderStatus>> TRANSITIONS = Map.of(
            PAID, List.of(SHIPPED, REFUNDING),
            SHIPPED, List.of(DELIVERED, REFUNDING),
            DELIVERED, List.of(COMPLETED, REFUNDING),
            COMPLETED, List.of(REFUNDING),
            REFUNDING, List.of(COMPLETED)
    );

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static OrderStatus of(String code) {
        try {
            return OrderStatus.valueOf(code.trim().toUpperCase());
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的订单状态: " + code);
        }
    }

    /** 校验流转是否合法，不合法抛 409 */
    public void checkTransitTo(OrderStatus target) {
        if (this == target) {
            throw new BizException(ErrorCode.CONFLICT, "订单已经是「" + target.label + "」状态");
        }
        if (!TRANSITIONS.get(this).contains(target)) {
            throw new BizException(ErrorCode.CONFLICT,
                    "不允许从「" + this.label + "」流转到「" + target.label + "」");
        }
    }

    /** 发货必须有运单号，否则客户查不到物流，AI 也会误报"尚未发货" */
    public boolean requiresTrackingNo() {
        return this == SHIPPED;
    }

    public boolean isCompleted() {
        return this == COMPLETED;
    }

    /** 该状态下运单号不允许被清空 */
    public boolean locksTrackingNo() {
        return this == SHIPPED || this == DELIVERED;
    }
}
