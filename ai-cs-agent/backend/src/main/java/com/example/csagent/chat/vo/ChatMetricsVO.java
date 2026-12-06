package com.example.csagent.chat.vo;

import java.time.LocalDate;
import java.util.List;

/**
 * 会话指标统计结果：日期区间 + 逐日曲线数据点 + 工具使用列表。
 *
 * @param start 统计起始日期（含）
 * @param end   统计结束日期（含）
 * @param rows  逐日数据点（正序，含补零的日期）
 * @param tools 区间内用过的工具（按调用次数倒序）；老消息没记方法名时为空列表
 */
public record ChatMetricsVO(
        LocalDate start,
        LocalDate end,
        List<ChatMetricsDayVO> rows,
        List<ChatToolUsageVO> tools) {
}
