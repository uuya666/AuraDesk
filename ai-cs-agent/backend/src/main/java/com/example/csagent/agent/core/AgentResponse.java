package com.example.csagent.agent.core;

import java.util.List;
import java.util.Map;

/**
 * 统一出参：成功与失败同一个结构，前端只判 {@code success}。
 *
 * <p>{@code status} 只有 OK / FAILED 两态。像「知识库没检索到」这种业务上的空结果
 * 仍然是 OK：Agent 正常执行完了，只是答案里说明没找到——
 * 把它标成 FAILED 会让监控把正常业务波动当成故障。
 *
 * @param errorCode 失败时的机器码，见 {@link AgentErrorCode#code()}
 * @param steps     执行轨迹，含路由决策一条
 * @param route     路由结果；非路由入口调用时为 null
 */
public record AgentResponse(
        String requestId,
        String agentId,
        String agentName,
        String status,
        boolean success,
        String answer,
        Map<String, Object> data,
        List<AgentStep> steps,
        AgentRoute route,
        long costMs,
        String errorCode,
        String errorMessage
) {

    public AgentResponse {
        data = data == null ? Map.of() : Map.copyOf(data);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    public static AgentResponse of(String requestId, AgentDescriptor descriptor,
                                   AgentResult result, long costMs) {
        return new AgentResponse(requestId, descriptor.id(), descriptor.name(), "OK", true,
                result.answer(), result.data(), result.steps(), result.route(), costMs, null, null);
    }

    public static AgentResponse failed(String requestId, AgentDescriptor descriptor,
                                       AgentErrorCode code, String message,
                                       List<AgentStep> steps, long costMs) {
        return new AgentResponse(requestId, descriptor.id(), descriptor.name(), "FAILED", false,
                message, Map.of(), steps, null, costMs, code.code(), message);
    }
}
