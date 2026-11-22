package com.example.csagent.chat.vo;

import java.time.LocalDate;

/**
 * 会话指标按天汇总行（返回给前端的曲线图数据点）。
 *
 * @param date        日期
 * @param toolCalls   当日工具调用次数
 * @param costMs      当日 AI 总耗时（毫秒）
 * @param totalTokens 当日总 token 数
 */
public record ChatMetricsDayVO(
        LocalDate date,
        long toolCalls,
        long costMs,
        long totalTokens) {
}
