package com.example.csagent.ticket.dto;

import jakarta.validation.constraints.Size;

/**
 * 工单指派请求。
 *
 * <p>优先用 {@code staffId}（前端下拉选客服账户）；{@code assignee} 保留给脚本与老调用方，
 * 直接写姓名、不关联账户。两者都不传返回 400。
 *
 * @param staffId  客服账户 ID
 * @param assignee 处理人姓名（手工填写，不关联账户）
 */
public record TicketAssignRequest(

        Long staffId,

        @Size(max = 50, message = "assignee 长度不能超过 50 个字符")
        String assignee
) {
}
