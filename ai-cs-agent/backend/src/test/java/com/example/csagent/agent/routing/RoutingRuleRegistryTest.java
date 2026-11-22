package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.example.csagent.agent.AgentTestFixtures.agent;
import static com.example.csagent.agent.AgentTestFixtures.properties;
import static com.example.csagent.agent.AgentTestFixtures.provider;
import static com.example.csagent.agent.AgentTestFixtures.registry;
import static com.example.csagent.agent.AgentTestFixtures.rule;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 规则库：yml 装载容错、运行时校验、顺序与增删。
 */
class RoutingRuleRegistryTest {

    private final AgentRegistry agents = registry(agent("router", 0), agent("chat", 90));

    @Test
    @DisplayName("yml 里单条配错只跳过该条，其余规则照常加载")
    void badYamlRuleIsSkipped() {
        RoutingProperties props = properties("chat",
                rule("r-ok", "chat", 50, "你好"),
                // 指向路由智能体自己 → 必须被拒，否则请求会在路由层无限递归
                rule("r-loop", RoutingAgent.AGENT_ID, 60, "循环"));

        RoutingRuleRegistry registry = new RoutingRuleRegistry(props, provider(agents));

        assertThat(registry.all()).extracting(RoutingRule::id).containsExactly("r-ok");
        assertThat(registry.loadErrors()).hasSize(1);
        assertThat(registry.loadErrors().get(0)).contains("r-loop");
    }

    @Test
    @DisplayName("装载顺序就是声明顺序：同分规则靠它决定胜负")
    void keepsDeclarationOrder() {
        RoutingProperties props = properties("chat",
                rule("z-last", "chat", 50, "a"),
                rule("a-first", "chat", 50, "b"),
                rule("m-mid", "chat", 50, "c"));

        RoutingRuleRegistry registry = new RoutingRuleRegistry(props, provider(agents));

        assertThat(registry.all()).extracting(RoutingRule::id)
                .containsExactly("z-last", "a-first", "m-mid");
    }

    @Test
    @DisplayName("运行时新增：目标 Agent 不存在直接拒绝")
    void addRejectsUnknownTarget() {
        RoutingRuleRegistry registry = new RoutingRuleRegistry(properties("chat"), provider(agents));

        assertThatThrownBy(() -> registry.add(RoutingRule.keyword(
                "r-ghost", "幽灵", "ghost", 50, null, "测试")))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("不存在的 Agent");
        assertThat(registry.all()).isEmpty();
    }

    @Test
    @DisplayName("运行时新增：缺关键词与正则的规则是「永远不会命中」的死规则，拒绝")
    void addRejectsEmptyMatcher() {
        RoutingRuleRegistry registry = new RoutingRuleRegistry(properties("chat"), provider(agents));

        assertThatThrownBy(() -> registry.add(new RoutingRule(
                "r-empty", "空规则", "chat", 50, true, java.util.List.of(), null, null)))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("至少要有一个关键词或正则");
    }

    @Test
    @DisplayName("新增后立即参与路由，删除后失效")
    void addThenRemove() {
        RoutingRuleRegistry registry = new RoutingRuleRegistry(properties("chat"), provider(agents));

        registry.add(RoutingRule.keyword("r-new", "新规则", "chat", 70, null, "内部测试"));

        assertThat(registry.enabled()).extracting(RoutingRule::id).containsExactly("r-new");
        assertThat(registry.find("r-new")).isPresent();

        assertThat(registry.remove("r-new")).isTrue();
        assertThat(registry.remove("r-new")).isFalse();
        assertThat(registry.enabled()).isEmpty();
    }

    @Test
    @DisplayName("停用的规则保留在列表里但不参与路由")
    void disabledRuleIsKeptButInactive() {
        RoutingProperties.Rule disabled = rule("r-off", "chat", 50, "停用");
        disabled.setEnabled(false);
        RoutingRuleRegistry registry = new RoutingRuleRegistry(
                properties("chat", disabled), provider(agents));

        assertThat(registry.all()).hasSize(1);
        assertThat(registry.enabled()).isEmpty();
    }
}
