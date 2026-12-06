package com.example.csagent.staff.vo;

import java.time.LocalDateTime;

/**
 * 客服账户展示对象。
 *
 * @param displayName       下拉与工单里显示的「角色-姓名」，例如「客服-小林」
 * @param builtIn           1 表示系统内置账户，前端据此禁用停用 / 删除按钮
 * @param pendingTickets    名下待处理工单数
 * @param processingTickets 名下处理中工单数
 */
public record StaffVO(
        Long id,
        String staffNo,
        String name,
        String displayName,
        String phone,
        String role,
        Integer enabled,
        Integer builtIn,
        String remark,
        long pendingTickets,
        long processingTickets,
        LocalDateTime createdAt
) {
}
