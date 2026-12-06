package com.example.csagent.ticket.service;

import com.example.csagent.common.Dicts;
import com.example.csagent.common.PageResult;
import com.example.csagent.ticket.dto.TicketCreateRequest;
import com.example.csagent.ticket.entity.Ticket;
import com.example.csagent.ticket.vo.TicketStatsVO;

/**
 * 工单服务：分页、创建、状态流转、指派与统计。
 *
 * <p>工单号由后端生成；状态与优先级取值集中在 {@link Dicts}。
 */
public interface TicketService {

    /**
     * 工单分页。
     *
     * @param assigneeId 只看某个客服名下的工单，null 表示不按人过滤
     * @param unassigned true 只看未指派（工作台的「待分配」用），与 assigneeId 同时传时以 assigneeId 为准
     */
    PageResult<Ticket> page(int pageNum, int pageSize, String status, String priority, String keyword,
                            Long assigneeId, Boolean unassigned);

    /** 取工单实体，不存在抛 404 */
    Ticket require(Long id);

    Ticket create(TicketCreateRequest request);

    Ticket updateStatus(Long id, String status);

    /**
     * 指派处理人。
     *
     * @param staffId  客服账户 ID；传了就校验存在且在岗，并写入姓名快照
     * @param assignee 手工填写的姓名，staffId 为空时使用
     */
    Ticket assign(Long id, Long staffId, String assignee);

    /**
     * 看板统计。
     *
     * @param assigneeId 只统计该客服名下的工单
     * @param unassigned true 只统计未指派的工单（工作台「未指派」范围用）
     */
    TicketStatsVO stats(Long assigneeId, Boolean unassigned);
}
