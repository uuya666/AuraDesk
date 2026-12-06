package com.example.csagent.chat.service.impl;

import com.example.csagent.chat.dto.ChatMetricsDayAgg;
import com.example.csagent.chat.mapper.ChatMetricsMapper;
import com.example.csagent.chat.service.ChatMetricsService;
import com.example.csagent.chat.vo.ChatMetricsDayVO;
import com.example.csagent.chat.vo.ChatMetricsVO;
import com.example.csagent.chat.vo.ChatToolUsageVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会话指标统计实现。
 *
 * <p>与售货报表同一套口径风格：默认近 14 天、最长 92 天、逐日补零，
 * 让曲线图在没数据的日子里也占一格，不忽长忽短。
 * 除逐日曲线外，还按工具名聚合一份「用了哪些工具」的列表。
 */
@Service
public class ChatMetricsServiceImpl implements ChatMetricsService {

    private static final int DEFAULT_DAYS = 14;
    private static final int MAX_DAYS = 92;

    private final ChatMetricsMapper chatMetricsMapper;

    public ChatMetricsServiceImpl(ChatMetricsMapper chatMetricsMapper) {
        this.chatMetricsMapper = chatMetricsMapper;
    }

    @Override
    public ChatMetricsVO daily(LocalDate startDate, LocalDate endDate) {
        DateRange range = resolveRange(startDate, endDate);

        Map<LocalDate, ChatMetricsDayAgg> byDay = new HashMap<>();
        for (ChatMetricsDayAgg agg : chatMetricsMapper.dailyAgg(range.start(), range.end())) {
            byDay.put(agg.getDay(), agg);
        }

        List<ChatMetricsDayVO> rows = new ArrayList<>();
        for (LocalDate day = range.start(); !day.isAfter(range.end()); day = day.plusDays(1)) {
            ChatMetricsDayAgg agg = byDay.get(day);
            long toolCalls = agg == null || agg.getToolCalls() == null ? 0L : agg.getToolCalls();
            long costMs = agg == null || agg.getCostMs() == null ? 0L : agg.getCostMs();
            long totalTokens = agg == null || agg.getTotalTokens() == null ? 0L : agg.getTotalTokens();
            rows.add(new ChatMetricsDayVO(day, toolCalls, costMs, totalTokens));
        }

        return new ChatMetricsVO(range.start(), range.end(), rows, toolUsage(range));
    }

    /**
     * 「用了哪些工具」：把区间内每条 assistant 消息的 tool_names 拆开计数。
     *
     * <p>排序按调用次数倒序，次数相同按方法名字母序，保证同一份数据每次打开顺序一致。
     * 老消息没有 tool_names，聚合出来是空列表，前端会提示明细从升级后开始记录。
     */
    private List<ChatToolUsageVO> toolUsage(DateRange range) {
        Map<String, Long> counter = new HashMap<>();
        for (String row : chatMetricsMapper.toolNameRows(range.start(), range.end())) {
            if (row == null) {
                continue;
            }
            for (String part : row.split(",")) {
                String name = part.trim();
                if (!name.isEmpty()) {
                    counter.merge(name, 1L, Long::sum);
                }
            }
        }
        return counter.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(e -> new ChatToolUsageVO(e.getKey(), e.getValue()))
                .toList();
    }

    /** 起止日期兜底与校验：默认近 14 天、结束不晚于今天、最长 92 天、起不能大于止 */
    private DateRange resolveRange(LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(DEFAULT_DAYS - 1L) : startDate;

        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_DAYS) {
            throw new BizException(ErrorCode.BAD_REQUEST, "日期范围不能超过 " + MAX_DAYS + " 天，当前 " + days + " 天");
        }
        return new DateRange(start, end);
    }

    private record DateRange(LocalDate start, LocalDate end) {
    }
}
