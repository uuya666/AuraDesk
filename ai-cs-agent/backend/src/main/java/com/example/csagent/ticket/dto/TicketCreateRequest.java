package com.example.csagent.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 手工创建工单
 *
 * @param customerId     客户ID（必填）
 * @param title          工单标题（必填，≤120 字）
 * @param content        问题描述（必填）
 * @param category       分类，不传默认 OTHER；取值 ORDER / LOGISTICS / REFUND / PRODUCT / OTHER
 * @param priority       优先级，不传默认 MEDIUM；取值 LOW / MEDIUM / HIGH / URGENT
 * @param conversationId 来源会话ID，可空
 * @param assignee       处理人姓名，可空（脚本/老调用方）
 * @param assigneeId     处理人客服账户ID，可空；传了会校验在岗并写入姓名快照
 */
public record TicketCreateRequest(

        @NotNull(message = "customerId 不能为空")
        Long customerId,

        @NotBlank(message = "title 不能为空")
        @Size(max = 120, message = "title 长度不能超过 120 个字符")
        String title,

        @NotBlank(message = "content 不能为空")
        @Size(max = 5000, message = "content 长度不能超过 5000 个字符")
        String content,

        String category,

        String priority,

        @Size(max = 64, message = "conversationId 长度不能超过 64")
        String conversationId,

        @Size(max = 50, message = "assignee 长度不能超过 50 个字符")
        String assignee,

        Long assigneeId
) {
}
