package com.example.csagent.staff.vo;

/**
 * 客服账户页顶部的统计卡。
 *
 * @param total             客服总数
 * @param enabled           在岗人数
 * @param disabled          停用人数
 * @param openTickets       全站在办工单（待处理 + 处理中）
 * @param unassignedTickets 其中还没指派给任何客服的
 */
public record StaffStatsVO(
        long total,
        long enabled,
        long disabled,
        long openTickets,
        long unassignedTickets
) {
}
