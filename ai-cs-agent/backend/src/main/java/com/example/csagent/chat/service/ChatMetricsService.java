package com.example.csagent.chat.service;

import com.example.csagent.chat.vo.ChatMetricsVO;

import java.time.LocalDate;

/**
 * 会话指标统计：按天看工具调用、AI 耗时与 token 消耗。
 */
public interface ChatMetricsService {

    /**
     * 按天聚合工具调用 / 耗时 / token。
     *
     * @param startDate 起始日期（含），不传默认近 14 天
     * @param endDate   结束日期（含），不传默认今天
     */
    ChatMetricsVO daily(LocalDate startDate, LocalDate endDate);
}
