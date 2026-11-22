package com.example.csagent.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 工单指派请求
 *
 * @param assignee 处理人姓名
 */
public record TicketAssignRequest(

        @NotBlank(message = "assignee 不能为空")
        @Size(max = 50, message = "assignee 长度不能超过 50 个字符")
        String assignee
) {
}
