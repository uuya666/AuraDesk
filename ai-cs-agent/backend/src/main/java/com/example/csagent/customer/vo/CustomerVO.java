package com.example.csagent.customer.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户列表 / 详情出参。
 *
 * <p>orderCount 与 totalAmount 由 SQL 聚合带出来，列表页一次渲染完，
 * 不用前端再逐个用户去查订单。
 */
public record CustomerVO(
        Long id,
        String name,
        String phone,
        /** 登录账号，没设置时为 null（只能用手机号登录） */
        String account,
        /** 头像 URL，没上传时为 null（前端显示姓氏首字） */
        String avatar,
        String level,
        String remark,
        Integer enabled,
        long orderCount,
        BigDecimal totalAmount,
        LocalDateTime createdAt
) {
}
