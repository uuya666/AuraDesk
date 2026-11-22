package com.example.csagent.ai.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * 工单结构化分析结果，直接作为 LLM 的输出类型。
 *
 * <p>字段必须用包装类型：模型可能返回 null。
 */
public record TicketAnalysis(

        @JsonPropertyDescription("工单分类，只能是 ORDER(订单) / LOGISTICS(物流) / REFUND(退款售后) / PRODUCT(商品) / OTHER(其他) 之一")
        String category,

        @JsonPropertyDescription("优先级，只能是 LOW / MEDIUM / HIGH / URGENT 之一；涉及资金损失、投诉、情绪激动给 HIGH 或 URGENT")
        String priority,

        @JsonPropertyDescription("不超过 30 字的工单标题，概括客户的核心诉求")
        String title,

        @JsonPropertyDescription("不超过 100 字的问题摘要，包含订单号等关键信息，供人工客服快速接手")
        String summary
) {
}
