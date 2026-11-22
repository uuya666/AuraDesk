package com.example.csagent.agent;

import com.example.csagent.agent.core.Agent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentRegistry;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResponse;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.routing.RoutingProperties;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Agent 测试用的最小替身。
 *
 * <p>刻意不用 {@code @SpringBootTest}：这里验证的是路由与模板逻辑，
 * 拉起整个容器会连带要求 MySQL / PG / 大模型 Key 全部就绪，
 * 单测就变成环境检查了。纯对象组装，毫秒级跑完。
 */
public final class AgentTestFixtures {

    private AgentTestFixtures() {
    }

    /** 最简 Agent：只记 id / order，不干活 */
    public static Agent agent(String id, int order) {
        return agent(id, order, true);
    }

    public static Agent agent(String id, int order, boolean supports) {
        AgentDescriptor descriptor = new AgentDescriptor(id, id, "测试智能体 " + id, List.of(), order);
        return new Agent() {
            @Override
            public AgentDescriptor descriptor() {
                return descriptor;
            }

            @Override
            public boolean supports(AgentRequest request) {
                return supports;
            }

            @Override
            public AgentResponse invoke(AgentRequest request, AgentContext context) {
                return AgentResponse.of(context.requestId(), descriptor,
                        AgentResult.of("handled by " + id), 1L);
            }
        };
    }

    public static AgentRegistry registry(Agent... agents) {
        return new AgentRegistry(List.of(agents));
    }

    /**
     * RoutingRuleRegistry 构造器要求 ObjectProvider（用来避免 Spring 循环依赖），
     * 测试里用 Mockito 直接给一个固定返回值的实现即可。
     */
    @SuppressWarnings("unchecked")
    public static ObjectProvider<AgentRegistry> provider(AgentRegistry registry) {
        ObjectProvider<AgentRegistry> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(registry);
        return provider;
    }

    /** 一条关键词规则 */
    public static RoutingProperties.Rule rule(String id, String target, int priority, String... keywords) {
        RoutingProperties.Rule rule = new RoutingProperties.Rule();
        rule.setId(id);
        rule.setName(id);
        rule.setTarget(target);
        rule.setPriority(priority);
        rule.setKeywords(new ArrayList<>(List.of(keywords)));
        return rule;
    }

    public static RoutingProperties properties(String defaultAgent, RoutingProperties.Rule... rules) {
        RoutingProperties properties = new RoutingProperties();
        properties.setDefaultAgent(defaultAgent);
        properties.setRules(new ArrayList<>(List.of(rules)));
        return properties;
    }
}
