package com.example.csagent.chat.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 会话指标按天聚合的原始行（SQL 直接映射用）。
 *
 * <p>只统计 assistant 消息（AI 回答），因为工具调用、耗时、token 都发生在 AI 这一侧；
 * user 消息不产生这些指标。归日看 created_at 的日期部分。
 */
@Data
public class ChatMetricsDayAgg {

    /** 归属日期 */
    private LocalDate day;

    /** 当日工具调用总次数 */
    private Long toolCalls;

    /** 当日 AI 总耗时（毫秒） */
    private Long costMs;

    /** 当日总 token（模型没返回 usage 时为 0） */
    private Long totalTokens;
}
