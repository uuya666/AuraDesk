package com.example.csagent.order.dto;

import jakarta.validation.constraints.Size;

/**
 * 订单物流信息修改入参。四个字段都可空，只更新传入的字段。
 *
 * @param logisticsCompany 快递公司，≤ 50 字符
 * @param trackingNo       运单号，≤ 50 字符；已发货/已签收的订单不允许清空
 * @param logisticsStatus  物流状态：PENDING / IN_TRANSIT / DELIVERED / RETURNING
 * @param logisticsInfo    最新轨迹描述，≤ 255 字符
 */
public record OrderLogisticsRequest(

        @Size(max = 50, message = "logisticsCompany 长度不能超过 50 个字符")
        String logisticsCompany,

        @Size(max = 50, message = "trackingNo 长度不能超过 50 个字符")
        String trackingNo,

        @Size(max = 20, message = "logisticsStatus 长度不能超过 20 个字符")
        String logisticsStatus,

        @Size(max = 255, message = "logisticsInfo 长度不能超过 255 个字符")
        String logisticsInfo
) {
}
