package com.example.csagent.ticket.vo;

/**
 * 工单看板统计
 *
 * @param total      工单总数
 * @param pending    待处理
 * @param processing 处理中
 * @param resolved   已解决
 * @param closed     已关闭
 * @param urgent     紧急工单数（priority=URGENT 且未关闭）
 */
public record TicketStatsVO(long total, long pending, long processing, long resolved, long closed, long urgent) {
}
