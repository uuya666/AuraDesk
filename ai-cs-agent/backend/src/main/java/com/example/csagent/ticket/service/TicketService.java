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

    PageResult<Ticket> page(int pageNum, int pageSize, String status, String priority, String keyword);

    /** 取工单实体，不存在抛 404 */
    Ticket require(Long id);

    Ticket create(TicketCreateRequest request);

    Ticket updateStatus(Long id, String status);

    Ticket assign(Long id, String assignee);

    TicketStatsVO stats();
}
