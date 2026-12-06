package com.example.csagent.ticket.controller;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.oplog.support.OpLog;
import com.example.csagent.ticket.dto.TicketAssignRequest;
import com.example.csagent.ticket.dto.TicketCreateRequest;
import com.example.csagent.ticket.dto.TicketStatusRequest;
import com.example.csagent.ticket.entity.Ticket;
import com.example.csagent.ticket.service.TicketService;
import com.example.csagent.ticket.vo.TicketStatsVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工单接口（客服后台使用）
 */
@Tag(name = "02. 工单", description = "工单列表、详情、创建、状态流转、指派、统计")
@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @Operation(summary = "工单分页列表",
            description = "支持按状态、优先级、关键词（标题/工单号/客户名/处理人）筛选；assigneeId 只看某个客服，unassigned=true 只看未指派")
    @GetMapping
    public R<com.example.csagent.common.PageResult<Ticket>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "priority", required = false) String priority,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "assigneeId", required = false) Long assigneeId,
            @RequestParam(name = "unassigned", required = false) Boolean unassigned) {
        return R.ok(ticketService.page(pageNum, pageSize, status, priority, keyword, assigneeId, unassigned));
    }

    @Operation(summary = "工单统计", description = "看板卡片数据；传 assigneeId 只统计该客服，unassigned=true 只统计未指派")
    @GetMapping("/stats")
    public R<TicketStatsVO> stats(@RequestParam(name = "assigneeId", required = false) Long assigneeId,
                                  @RequestParam(name = "unassigned", required = false) Boolean unassigned) {
        return R.ok(ticketService.stats(assigneeId, unassigned));
    }

    @Operation(summary = "工单详情")
    @GetMapping("/{id}")
    public R<Ticket> detail(@PathVariable("id") Long id) {
        return R.ok(ticketService.require(id));
    }

    @Operation(summary = "创建工单", description = "手工建单；AI 通过 createTicket 工具建单走的是同一套业务规则")
    @OpLog(module = "TICKET", action = "CREATE")
    @PostMapping
    public R<Ticket> create(@Valid @RequestBody TicketCreateRequest request) {
        return R.ok(ticketService.create(request));
    }

    @Operation(summary = "工单状态流转",
            description = "合法流转：PENDING→PROCESSING/CLOSED，PROCESSING→PENDING/RESOLVED/CLOSED，RESOLVED→PROCESSING/CLOSED；非法流转返回 409")
    @PutMapping("/{id}/status")
    @OpLog(module = "TICKET", action = "STATUS")
    public R<Ticket> updateStatus(@PathVariable("id") Long id,
                                  @Valid @RequestBody TicketStatusRequest request) {
        return R.ok(ticketService.updateStatus(id, request.status()));
    }

    @Operation(summary = "指派处理人",
            description = "传 staffId 指派给客服账户（校验在岗，写入「客服-小林」快照并自动转处理中）；也可只传 assignee 手工填写；已关闭工单不可指派（409）")
    @PutMapping("/{id}/assign")
    @OpLog(module = "TICKET", action = "ASSIGN")
    public R<Ticket> assign(@PathVariable("id") Long id,
                            @Valid @RequestBody TicketAssignRequest request) {
        return R.ok(ticketService.assign(id, request.staffId(), request.assignee()));
    }

    /** 示例：如何抛业务异常（业务代码可删） */
    @Operation(summary = "触发业务异常示例", description = "仅用于演示统一异常结构，业务代码可删除")
    @GetMapping("/demo/error")
    public R<Void> demoError() {
        throw new BizException(ErrorCode.CONFLICT, "这是一条演示用的业务异常");
    }
}
