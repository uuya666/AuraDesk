package com.example.csagent.customer.vo;

/**
 * 顶栏搜索切换用户的结果。
 *
 * <p>matchType 说明这次是按什么命中的：{@code ID}（用户 ID）、{@code PHONE}（手机号）、
 * {@code ORDER_NO}（订单号，此时 matchedOrderNo 有值），前端据此提示「已切换」的来源。
 */
public record CustomerLookupVO(
        CustomerVO customer,
        String matchType,
        String matchedOrderNo
) {
}
