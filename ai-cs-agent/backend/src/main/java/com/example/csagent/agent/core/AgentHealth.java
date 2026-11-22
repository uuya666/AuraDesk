package com.example.csagent.agent.core;

/**
 * 健康状态：给运维看「这个 Agent 现在能不能用」，不参与路由打分。
 *
 * <p>刻意不把「不健康」的 Agent 直接摘掉：向量服务挂了但关键词兜底还能用，
 * 自动摘流会让客户连兜底结果都拿不到。
 */
public record AgentHealth(String agentId, boolean up, String detail) {

    public static AgentHealth up(String agentId) {
        return new AgentHealth(agentId, true, "ok");
    }

    public static AgentHealth down(String agentId, String detail) {
        return new AgentHealth(agentId, false, detail);
    }
}
