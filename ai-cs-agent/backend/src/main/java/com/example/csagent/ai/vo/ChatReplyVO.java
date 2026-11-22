package com.example.csagent.ai.vo;

import com.example.csagent.ai.trace.ToolTrace;

import java.util.List;

/**
 * 同步对话结果
 *
 * @param conversationId 会话ID，前端下次请求要带上它
 * @param traceId        本轮链路ID，可用于 GET /api/chat/traces/{traceId} 回看工具调用
 * @param answer         回答文本（导购轮次是一句人话摘要，同时作为历史消息落库）
 * @param costMs         本轮总耗时（毫秒）
 * @param toolTraces     本轮发生的工具调用轨迹，没有调用则为空数组
 * @param usage          本轮 token 消耗，模型未返回时为 null；导购轮次不调模型，恒为 null
 * @param advisor        导购富数据（推荐列表 / 购买方案）；普通对话为 null
 */
public record ChatReplyVO(String conversationId,
                          String traceId,
                          String answer,
                          long costMs,
                          List<ToolTrace> toolTraces,
                          TokenUsageVO usage,
                          ChatAdvisorVO advisor) {
}
