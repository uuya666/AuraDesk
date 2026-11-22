package com.example.csagent.ai.service;

import com.example.csagent.ai.dto.ChatRequest;
import com.example.csagent.ai.model.TicketAnalysis;
import com.example.csagent.ai.vo.AiHealthVO;
import com.example.csagent.ai.vo.ChatReplyVO;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 对话编排服务：同步对话、流式对话、工单分析、健康检查与流取消。
 *
 * <p>工具调用、会话记忆、Trace 记录都在这一层串起来，Controller 只做协议转换。
 */
public interface AgentService {

    ChatReplyVO chat(ChatRequest request);

    SseEmitter chatStream(ChatRequest request);

    /** 单句分析：判情绪/意图/优先级，返回结构化结果 */
    TicketAnalysis analyze(String content);

    AiHealthVO health();

    boolean cancelStream(String traceId);
}
