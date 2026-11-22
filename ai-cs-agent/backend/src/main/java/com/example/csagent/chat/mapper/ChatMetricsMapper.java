package com.example.csagent.chat.mapper;

import com.example.csagent.chat.dto.ChatMetricsDayAgg;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 会话指标的读模型：按天聚合工具调用、耗时与 token。
 *
 * <p>口径：只统计 assistant 消息（AI 回答侧），归日看 DATE(created_at)。
 * tool_calls / cost_ms / total_tokens 可能为空（老数据或模型没返回 usage），统一 COALESCE 成 0。
 */
public interface ChatMetricsMapper {

    @Select("""
            SELECT DATE(created_at)                              AS day,
                   COALESCE(SUM(tool_calls), 0)                  AS tool_calls,
                   COALESCE(SUM(cost_ms), 0)                     AS cost_ms,
                   COALESCE(SUM(total_tokens), 0)                AS total_tokens
            FROM chat_message
            WHERE role = 'assistant'
              AND DATE(created_at) BETWEEN #{start} AND #{end}
            GROUP BY day
            ORDER BY day
            """)
    List<ChatMetricsDayAgg> dailyAgg(@Param("start") LocalDate start, @Param("end") LocalDate end);
}
