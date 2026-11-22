package com.example.csagent.order.vo;

/**
 * 订单页顶部的统计卡。
 *
 * @param total      全部订单
 * @param paid       已付款（待发货）
 * @param shipped    已发货（在途）
 * @param delivered  已签收
 * @param completed  已完成
 * @param refunding  退款中
 */
public record OrderStatsVO(
        long total,
        long paid,
        long shipped,
        long delivered,
        long completed,
        long refunding
) {
}
