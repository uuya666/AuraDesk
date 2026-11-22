package com.example.csagent.ticket.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 工单状态流转请求
 *
 * @param status 目标状态：PENDING / PROCESSING / RESOLVED / CLOSED
 */
public record TicketStatusRequest(

        @NotBlank(message = "status 不能为空")
        String status
) {
}
