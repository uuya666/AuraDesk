package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.AgentRoute;

import java.util.List;

/**
 * 路由决策结果。
 *
 * @param route       最终交给谁 + 为什么
 * @param candidates  同时命中的规则（按得分倒序），排查「是不是被更高优先级的规则抢走了」
 * @param text        实际参与匹配的文本，含 params / context（按配置决定）
 */
public record RouteDecision(AgentRoute route, List<String> candidates, String text) {

    public RouteDecision {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}
