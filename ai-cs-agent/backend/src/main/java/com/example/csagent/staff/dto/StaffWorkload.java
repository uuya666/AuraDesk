package com.example.csagent.staff.dto;

import lombok.Data;

/**
 * 客服在办工单数（按 assignee_id 聚合）。
 *
 * <p>用普通类而不是 record：MyBatis 的列名到属性是 setter 映射，
 * 不用依赖编译期 -parameters 把构造参数名带出来。
 */
@Data
public class StaffWorkload {

    private Long staffId;

    /** 待处理工单数 */
    private Long pendingTickets;

    /** 处理中工单数 */
    private Long processingTickets;
}
