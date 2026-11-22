package com.example.csagent.agent.vo;

import java.util.List;

/**
 * 智能体清单项：给前端/运营看「现在有哪些能力、各自健不健康」。
 *
 * @param order 越小越优先，解释同分路由时为什么选了它
 */
public record AgentInfoVO(
        String agentId,
        String name,
        String description,
        List<String> capabilities,
        int order,
        boolean up,
        String healthDetail
) {
}
