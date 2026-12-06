package com.example.csagent.agent.impl;

import com.example.csagent.agent.core.AbstractAgent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.core.AgentStep;
import com.example.csagent.ai.support.ChatClientHolder;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 通用对话兜底：前面的规则都没命中时，交给客服对话模型。
 *
 * <p>它是「兜底」不是「默认」——路由规则漏配时至少还有人接话，
 * 但业务类问题（报表、推荐、政策）应该由专门的模块处理：
 * 模型答业务数据容易编，专用模块查的是真库。
 */
@Component
public class ChatAgent extends AbstractAgent {

    public static final String AGENT_ID = "chat";

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "通用对话",
            "兜底对话：没有命中专用模块时，由客服大模型直接应答",
            List.of("chat.general"), 90);

    private final ChatClientHolder chatClientHolder;

    public ChatAgent(ChatClientHolder chatClientHolder) {
        this.chatClientHolder = chatClientHolder;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
        // 会话隔离：调用方没给 sessionId 就开一个临时会话，避免不同请求串上下文
        String conversationId = request.sessionId() != null && !request.sessionId().isBlank()
                ? request.sessionId()
                : "agent-" + UUID.randomUUID();

        long start = System.currentTimeMillis();
        String answer;
        try {
            answer = chatClientHolder.get().prompt()
                    .user(request.text())
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .call()
                    .content();
        } catch (Exception e) {
            throw AgentException.upstream("对话模型调用失败：" + brief(e.getMessage()), e);
        }
        steps.add(AgentStep.ok("模型应答", "会话 " + conversationId,
                System.currentTimeMillis() - start));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conversationId", conversationId);

        String text = answer == null || answer.isBlank() ? "抱歉，我这边暂时没有生成有效回复，请稍后再试。" : answer;
        return new AgentResult(text, data, List.copyOf(steps), null);
    }
}
