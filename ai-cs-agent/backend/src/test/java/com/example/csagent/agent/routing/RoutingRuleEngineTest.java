package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRegistry;
import com.example.csagent.agent.core.AgentRequest;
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
 * 路由决策：优先级、同分顺序、显式指定、默认兜底、未知目标。
 *
 * <p>决策顺序是这个框架对外承诺的一部分（见 {@link RoutingRuleEngine} 类注释），
 * 任何改动都应该在这里体现。
 */
class RoutingRuleEngineTest {

    private final AgentRegistry agents = registry(
            agent("router", 0), agent("knowledge-qa", 10), agent("sales-report", 15),
            agent("product-advisor", 20), agent("chat", 90));

    private RoutingRuleEngine engine(RoutingProperties props) {
        return new RoutingRuleEngine(
                new RoutingRuleRegistry(props, provider(agents)), props);
    }

    @Test
    @DisplayName("多条规则同时命中：优先级高的胜出")
    void higherPriorityWins() {
        RoutingRuleEngine engine = engine(properties("chat",
                rule("r-product", "product-advisor", 70, "推荐"),
                rule("r-sales", "sales-report", 80, "销售额")));

        RouteDecision decision = engine.decide(AgentRequest.of("看下销售额，顺便推荐个商品"), agents);

        assertThat(decision.route().agentId()).isEqualTo("sales-report");
        assertThat(decision.route().ruleId()).isEqualTo("r-sales");
        assertThat(decision.candidates()).hasSize(2);
    }

    @Test
    @DisplayName("同分时先声明的规则胜出，保证同一输入结果可复现")
    void tieGoesToFirstDeclared() {
        RoutingRuleEngine engine = engine(properties("chat",
                rule("r-first", "knowledge-qa", 60, "退货"),
                rule("r-second", "product-advisor", 60, "退货")));

        RouteDecision decision = engine.decide(AgentRequest.of("我要退货"), agents);

        assertThat(decision.route().ruleId()).isEqualTo("r-first");
        assertThat(decision.route().agentId()).isEqualTo("knowledge-qa");
    }

    @Test
    @DisplayName("preferredAgent 直接生效，跳过规则匹配")
    void explicitAgentSkipsRules() {
        RoutingRuleEngine engine = engine(properties("chat",
                rule("r-sales", "sales-report", 80, "销售额")));

        RouteDecision decision = engine.decide(
                new AgentRequest("看下销售额", null, "product-advisor", null, null), agents);

        assertThat(decision.route().agentId()).isEqualTo("product-advisor");
        assertThat(decision.route().explicit()).isTrue();
        assertThat(decision.route().ruleId()).isEqualTo("explicit");
    }

    @Test
    @DisplayName("preferredAgent 不存在：报输入错误，不静默改道")
    void explicitAgentMustExist() {
        RoutingRuleEngine engine = engine(properties("chat"));

        assertThatThrownBy(() -> engine.decide(
                new AgentRequest("看下销售额", null, "ghost", null, null), agents))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("ghost");
    }

    @Test
    @DisplayName("规则全不命中：落到 default-agent")
    void fallsBackToDefaultAgent() {
        RoutingRuleEngine engine = engine(properties("chat",
                rule("r-sales", "sales-report", 80, "销售额")));

        RouteDecision decision = engine.decide(AgentRequest.of("今天天气不错"), agents);

        assertThat(decision.route().agentId()).isEqualTo("chat");
        assertThat(decision.route().ruleId()).isEqualTo("default");
    }

    @Test
    @DisplayName("规则指向未注册的 Agent：跳过该规则并继续，不拖垮整条链路")
    void skipsRuleWithUnknownTarget() {
        RoutingRuleEngine engine = engine(properties("knowledge-qa",
                rule("r-ghost", "ghost-agent", 99, "报表")));

        RouteDecision decision = engine.decide(AgentRequest.of("来个报表"), agents);

        assertThat(decision.route().agentId()).isEqualTo("knowledge-qa");
        assertThat(decision.candidates()).isEmpty();
    }

    @Test
    @DisplayName("default-agent 也指向不存在的 Agent：退到第一个 supports 为真的模块")
    void fallsBackToFirstSupportingAgent() {
        RoutingRuleEngine engine = engine(properties("ghost-agent"));

        RouteDecision decision = engine.decide(AgentRequest.of("你好"), agents);

        assertThat(decision.route().agentId()).isEqualTo("knowledge-qa");
        assertThat(decision.route().reason()).contains("第一个支持");
    }

    @Test
    @DisplayName("没有任何模块愿意处理：抛 NOT_SUPPORTED")
    void nobodySupports() {
        AgentRegistry picky = registry(agent("router", 0), agent("chat", 90, false));
        RoutingProperties props = properties(null);
        RoutingRuleEngine engine = new RoutingRuleEngine(
                new RoutingRuleRegistry(props, provider(picky)), props);

        assertThatThrownBy(() -> engine.decide(AgentRequest.of("随便"), picky))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("没有能处理");
    }

    @Test
    @DisplayName("context 参与匹配：同句话在不同页面可以走不同模块")
    void contextTakesPartInMatching() {
        RoutingRuleEngine engine = engine(properties("chat",
                // 只拼 value，键不参与，所以规则里写 orders 而不是 page:orders
                rule("r-order", "knowledge-qa", 60, "orders")));

        AgentRequest onOrderPage = new AgentRequest("帮我看看这单", null, null, null,
                java.util.Map.of("page", "orders"));
        AgentRequest onHome = new AgentRequest("帮我看看这单", null, null, null, null);

        assertThat(engine.decide(onOrderPage, agents).route().agentId()).isEqualTo("knowledge-qa");
        assertThat(engine.decide(onHome, agents).route().agentId()).isEqualTo("chat");
    }

    @Test
    @DisplayName("关掉 match-params-and-context 后只看原话，参数不再影响路由")
    void contextIgnoredWhenDisabled() {
        RoutingProperties props = properties("chat", rule("r-order", "knowledge-qa", 60, "orders"));
        props.setMatchParamsAndContext(false);
        RoutingRuleEngine engine = engine(props);

        AgentRequest onOrderPage = new AgentRequest("帮我看看这单", null, null, null,
                java.util.Map.of("page", "orders"));

        assertThat(engine.decide(onOrderPage, agents).route().agentId()).isEqualTo("chat");
    }
}
