package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.Agent;
import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRegistry;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentRoute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 路由引擎：只做「选谁」，不执行。
 *
 * <p>决策优先级从高到低：
 * <ol>
 *   <li>{@code preferredAgent}：调用方指定，直接采纳（不存在则报错，不静默改道）；</li>
 *   <li>规则命中：按得分取最高，同分保留配置顺序靠前的；</li>
 *   <li>默认 Agent：{@code app.agent.routing.default-agent}；</li>
 *   <li>最后兜底：第一个 supports() 为真的 Agent（按 order）。</li>
 * </ol>
 *
 * <p>第 4 条是关键：规则是人配的，总会漏；漏了就退到「愿意处理的人」，
 * 而不是直接告诉客户「没有智能体能处理」。
 */
@Component
public class RoutingRuleEngine {

    private static final Logger log = LoggerFactory.getLogger(RoutingRuleEngine.class);

    private final RoutingRuleRegistry ruleRegistry;
    private final RoutingProperties properties;

    public RoutingRuleEngine(RoutingRuleRegistry ruleRegistry, RoutingProperties properties) {
        this.ruleRegistry = ruleRegistry;
        this.properties = properties;
    }

    public RouteDecision decide(AgentRequest request, AgentRegistry agents) {
        // ① 显式指定
        String preferred = request.preferredAgent();
        if (preferred != null && !preferred.isBlank()) {
            if (!agents.contains(preferred)) {
                throw AgentException.invalidInput("指定的智能体不存在：" + preferred);
            }
            return new RouteDecision(AgentRoute.explicit(preferred), List.of(), request.text());
        }

        String text = buildMatchText(request);
        List<RoutingRule> matched = new ArrayList<>();
        RoutingRule best = null;
        int bestScore = -1;

        for (RoutingRule rule : ruleRegistry.enabled()) {
            if (RoutingAgent.AGENT_ID.equals(rule.targetAgent())) {
                continue;
            }
            if (!rule.matches(text)) {
                continue;
            }
            if (!agents.contains(rule.targetAgent())) {
                // 配置指向了还没上线的 Agent：跳过并告警，别让整条链路失败
                log.warn("路由规则 {} 指向不存在的 Agent {}，已跳过", rule.id(), rule.targetAgent());
                continue;
            }
            matched.add(rule);
            int score = rule.score(text);
            // 严格大于才替换：同分时先声明的规则胜出，保证同一输入的路由结果稳定
            if (score > bestScore) {
                best = rule;
                bestScore = score;
            }
        }

        if (best != null) {
            List<String> candidates = matched.stream()
                    .sorted(Comparator.comparingInt((RoutingRule r) -> r.score(text)).reversed())
                    .map(r -> r.id() + "(" + r.score(text) + ")")
                    .toList();
            return new RouteDecision(
                    AgentRoute.byRule(best.targetAgent(), best.id(),
                            "命中规则「" + displayName(best) + "」，得分 " + bestScore, bestScore),
                    candidates, text);
        }

        // ② 默认 Agent
        String defaultAgent = properties.getDefaultAgent();
        if (defaultAgent != null && !defaultAgent.isBlank()
                && !RoutingAgent.AGENT_ID.equals(defaultAgent) && agents.contains(defaultAgent)) {
            return new RouteDecision(AgentRoute.fallback(defaultAgent, "未命中任何规则，使用默认智能体"),
                    List.of(), text);
        }

        // ③ 愿意处理的第一个
        for (Agent agent : agents.supporting(request)) {
            if (RoutingAgent.AGENT_ID.equals(agent.descriptor().id())) {
                continue;
            }
            return new RouteDecision(AgentRoute.fallback(agent.descriptor().id(),
                    "未命中规则且默认智能体不可用，交给第一个支持该请求的智能体"), List.of(), text);
        }

        throw AgentException.unsupported("没有能处理该请求的智能体，请检查路由规则配置");
    }

    /**
     * 参与匹配的文本：原话 + params / context 的值。
     *
     * <p>把 context 也拼进来，是为了支持「按页面路由」：
     * 在订单页点「帮我看看这单」时，context={page:orders, orderNo:...} 会命中订单类规则，
     * 而同样一句话从首页说出来就该走通用对话。
     */
    private String buildMatchText(AgentRequest request) {
        if (!properties.isMatchParamsAndContext()) {
            return request.text();
        }
        StringBuilder sb = new StringBuilder(request.text());
        request.params().values().forEach(v -> sb.append(' ').append(v));
        request.context().values().forEach(v -> sb.append(' ').append(v));
        return sb.toString();
    }

    private static String displayName(RoutingRule rule) {
        return rule.name() == null || rule.name().isBlank() ? rule.id() : rule.name();
    }
}
