package com.example.csagent.agent.core;

import java.util.List;
import java.util.Map;

/**
 * Agent 的业务结果（框架组装出参前的中间态）。
 *
 * <p>子类只负责「答什么、带什么数据、走过哪些步骤」，requestId / 耗时 / 错误码
 * 这些由 {@link AbstractAgent} 统一填，避免每个实现各写一遍还写不一致。
 */
public record AgentResult(
        String answer,
        Map<String, Object> data,
        List<AgentStep> steps,
        AgentRoute route
) {

    public AgentResult {
        data = data == null ? Map.of() : Map.copyOf(data);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    public static AgentResult of(String answer) {
        return new AgentResult(answer, Map.of(), List.of(), null);
    }

    public static AgentResult of(String answer, Map<String, Object> data) {
        return new AgentResult(answer, data, List.of(), null);
    }

    public AgentResult withRoute(AgentRoute route) {
        return new AgentResult(answer, data, steps, route);
    }
}
