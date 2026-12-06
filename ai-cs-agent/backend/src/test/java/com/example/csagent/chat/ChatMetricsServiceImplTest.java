package com.example.csagent.chat;

import com.example.csagent.chat.dto.ChatMetricsDayAgg;
import com.example.csagent.chat.mapper.ChatMetricsMapper;
import com.example.csagent.chat.service.impl.ChatMetricsServiceImpl;
import com.example.csagent.chat.vo.ChatMetricsVO;
import com.example.csagent.chat.vo.ChatToolUsageVO;
import com.example.csagent.common.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 「会话指标统计 → 工具调用」列表：把落库的 tool_names 拆开计数。
 *
 * <p>口径要求：列表里的次数加起来必须等于指标卡里的「工具调用」总次数，
 * 所以同一条消息里重复调用的方法要按次数累计，不能去重。
 */
class ChatMetricsServiceImplTest {

    private ChatMetricsMapper mapper;
    private ChatMetricsServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(ChatMetricsMapper.class);
        service = new ChatMetricsServiceImpl(mapper);
    }

    @Test
    @DisplayName("同名工具跨消息累计，按次数倒序，次数相同按方法名排")
    void aggregatesByToolName() {
        when(mapper.dailyAgg(any(), any())).thenReturn(List.of());
        when(mapper.toolNameRows(any(), any())).thenReturn(List.of(
                "searchKnowledge,queryOrder,searchKnowledge",
                "queryOrder",
                "trackLogistics"));

        ChatMetricsVO vo = service.daily(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 22));

        assertThat(vo.tools()).extracting(ChatToolUsageVO::name)
                .containsExactly("queryOrder", "searchKnowledge", "trackLogistics");
        assertThat(vo.tools()).extracting(ChatToolUsageVO::calls)
                .containsExactly(2L, 2L, 1L);
        // 次数合计与「工具调用」总数一致：老数据里 tool_names 与 tool_calls 是同源写入
        assertThat(vo.tools().stream().mapToLong(ChatToolUsageVO::calls).sum()).isEqualTo(5L);
    }

    @Test
    @DisplayName("老消息没有方法名：列表为空，不抛异常")
    void emptyWhenNoNamesRecorded() {
        when(mapper.dailyAgg(any(), any())).thenReturn(List.<ChatMetricsDayAgg>of());
        when(mapper.toolNameRows(any(), any())).thenReturn(List.of());

        ChatMetricsVO vo = service.daily(null, null);

        assertThat(vo.tools()).isEmpty();
        // 逐日曲线照样补零：14 天默认区间
        assertThat(vo.rows()).hasSize(14);
    }

    @Test
    @DisplayName("脏数据容错：空串、多余空格、连续逗号都能跳过")
    void skipsBlankNames() {
        when(mapper.dailyAgg(any(), any())).thenReturn(List.of());
        when(mapper.toolNameRows(any(), any())).thenReturn(List.of(
                " searchKnowledge , ,queryOrder,,",
                "  "));

        ChatMetricsVO vo = service.daily(LocalDate.of(2026, 11, 22), LocalDate.of(2026, 11, 22));

        assertThat(vo.tools()).extracting(ChatToolUsageVO::name)
                .containsExactly("queryOrder", "searchKnowledge");
    }

    @Test
    @DisplayName("区间校验沿用原规则：起不能晚于止、最长 92 天")
    void validatesRange() {
        assertThatThrownBy(() -> service.daily(LocalDate.of(2026, 11, 22), LocalDate.of(2026, 11, 1)))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.daily(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .isInstanceOf(BizException.class);
    }
}
