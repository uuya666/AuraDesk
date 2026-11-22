package com.example.csagent.agent.core;

/**
 * 路由决策结果，随出参返回，便于解释「为什么是它接的」。
 *
 * @param agentId  最终处理者
 * @param ruleId   命中的规则 id；指定 agent 时为 {@code explicit}
 * @param reason   人话说明
 * @param score    规则得分，0 表示默认兜底
 * @param explicit 是否是调用方显式指定
 */
public record AgentRoute(String agentId, String ruleId, String reason, int score, boolean explicit) {

    public static AgentRoute explicit(String agentId) {
        return new AgentRoute(agentId, "explicit", "调用方指定了 preferredAgent", Integer.MAX_VALUE, true);
    }

    public static AgentRoute byRule(String agentId, String ruleId, String reason, int score) {
        return new AgentRoute(agentId, ruleId, reason, score, false);
    }

    public static AgentRoute fallback(String agentId, String reason) {
        return new AgentRoute(agentId, "default", reason, 0, false);
    }
}
