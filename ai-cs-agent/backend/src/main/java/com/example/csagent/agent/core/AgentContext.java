package com.example.csagent.agent.core;

import java.util.Map;

/**
 * 一次调用的执行上下文。与 {@link AgentRequest#context()} 的区别：
 * 这里是「框架生成的」，request.context 是「调用方传的」。
 *
 * @param requestId 本次调用 id，日志与链路追踪用
 * @param traceId   串起路由与下游的追踪号
 * @param attributes 框架级附加信息（如登录用户），Agent 只读
 */
public record AgentContext(
        String requestId,
        String traceId,
        String sessionId,
        String userId,
        Map<String, Object> attributes
) {

    public AgentContext {
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    public static AgentContext of(String requestId, String traceId, String sessionId, String userId) {
        return new AgentContext(requestId, traceId, sessionId, userId, Map.of());
    }

    public Object attr(String key) {
        return attributes.get(key);
    }
}
