package com.example.csagent.agent.core;

import java.util.List;

/**
 * 智能体描述：注册表与路由靠它识别一个 Agent，不靠类名。
 *
 * @param id           全局唯一，路由规则的 target 就是它；小写中划线，如 {@code product-advisor}
 * @param name         展示名，前端与日志用
 * @param description  一句话说明「它能干什么」，运营配规则时看这个
 * @param capabilities 能力标签，供前端分组与规则推荐，如 {@code product.search}
 * @param order        同分路由时的兜底顺序，越小越优先
 */
public record AgentDescriptor(
        String id,
        String name,
        String description,
        List<String> capabilities,
        int order
) {

    public AgentDescriptor {
        capabilities = capabilities == null ? List.of() : List.copyOf(capabilities);
    }

    public static AgentDescriptor of(String id, String name, String description, String... capabilities) {
        return new AgentDescriptor(id, name, description, List.of(capabilities), 100);
    }
}
