package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.Agent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentErrorCode;
import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRegistry;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResponse;
import com.example.csagent.agent.core.AgentRoute;
import com.example.csagent.agent.core.AgentStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 路由工作流智能体：看懂请求 → 选一个处理模块 → 把结果原样带回来。
 *
 * <p>它自己不产出业务内容，只做三件事：
 * <ol>
 *   <li>调 {@link RoutingRuleEngine} 选目标；</li>
 *   <li>委派目标 Agent 执行，并把「路由」这一步补进执行轨迹；</li>
 *   <li>透传失败原因——子 Agent 挂了，这里不能假装成功。</li>
 * </ol>
 *
 * <p>不继承 {@code AbstractAgent}：模板基类只表达「成功 / 内部异常」，
 * 而编排者需要原样透传子 Agent 的错误码（比如子 Agent 报 422，
 * 这里改成 500 会让调用方误判）。
 */
@Component
public class RoutingAgent implements Agent {

    public static final String AGENT_ID = "router";

    private static final Logger log = LoggerFactory.getLogger(RoutingAgent.class);

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "路由智能体",
            "根据请求内容、意图与上下文选择处理模块：商品推荐 / 知识库问答 / 售货报表 / 通用对话",
            List.of("agent.route", "workflow.orchestrate"), 0);

    private final RoutingRuleEngine ruleEngine;

    /** 延迟取 AgentRegistry：它构造时要把本 Bean 收进 List，直接注入会循环依赖 */
    private final ObjectProvider<AgentRegistry> agentRegistryProvider;

    public RoutingAgent(RoutingRuleEngine ruleEngine, ObjectProvider<AgentRegistry> agentRegistryProvider) {
        this.ruleEngine = ruleEngine;
        this.agentRegistryProvider = agentRegistryProvider;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    /** 路由智能体什么都能接；实际选谁由规则决定 */
    @Override
    public boolean supports(AgentRequest request) {
        return true;
    }

    @Override
    public AgentResponse invoke(AgentRequest request, AgentContext context) {
        long start = System.currentTimeMillis();
        List<AgentStep> steps = new ArrayList<>();
        AgentContext ctx = context == null
                ? AgentContext.of("adhoc", "adhoc", request == null ? null : request.sessionId(), null)
                : context;

        try {
            if (request == null || request.text().isEmpty()) {
                throw AgentException.invalidInput("输入不能为空");
            }

            AgentRegistry registry = agentRegistryProvider.getObject();

            // ① 选路
            long routeStart = System.currentTimeMillis();
            RouteDecision decision = ruleEngine.decide(request, registry);
            AgentRoute route = decision.route();
            steps.add(AgentStep.ok("路由",
                    route.reason() + "（规则 " + route.ruleId() + "，得分 " + route.score() + "）",
                    System.currentTimeMillis() - routeStart));

            // ② 委派
            Agent target = registry.require(route.agentId());
            if (target == this) {
                // 规则校验已经挡住这种配置，这里再守一层，避免无限递归打爆栈
                throw new AgentException(AgentErrorCode.INTERNAL, "路由目标不能是路由智能体本身");
            }

            AgentResponse response = target.invoke(request, ctx);
            steps.addAll(response.steps());
            long cost = System.currentTimeMillis() - start;

            Map<String, Object> data = new LinkedHashMap<>(response.data());
            data.put("routedTo", route.agentId());
            data.put("routeRule", route.ruleId());
            data.put("matchedRules", decision.candidates());

            if (!response.success()) {
                log.warn("路由到 {} 后执行失败：{}", route.agentId(), response.errorMessage());
                return new AgentResponse(ctx.requestId(), DESCRIPTOR.id(), DESCRIPTOR.name(),
                        "FAILED", false, response.answer(), data, steps, route, cost,
                        response.errorCode(), response.errorMessage());
            }

            return new AgentResponse(ctx.requestId(), DESCRIPTOR.id(), DESCRIPTOR.name(),
                    "OK", true, response.answer(), data, steps, route, cost, null, null);

        } catch (AgentException e) {
            log.warn("路由失败：{} {}", e.errorCode().code(), e.getMessage());
            steps.add(AgentStep.fail("路由", e.getMessage(), System.currentTimeMillis() - start));
            return AgentResponse.failed(ctx.requestId(), DESCRIPTOR, e.errorCode(), e.getMessage(),
                    steps, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.error("路由智能体未预期异常", e);
            steps.add(AgentStep.fail("路由", "内部异常", System.currentTimeMillis() - start));
            return AgentResponse.failed(ctx.requestId(), DESCRIPTOR, AgentErrorCode.INTERNAL,
                    "处理失败，请稍后重试", steps, System.currentTimeMillis() - start);
        }
    }

    /** 健康状态看下游：路由本身无状态，只要注册表里有可用的处理模块就算健康 */
    @Override
    public com.example.csagent.agent.core.AgentHealth health() {
        try {
            int count = agentRegistryProvider.getObject().size();
            return count > 1
                    ? com.example.csagent.agent.core.AgentHealth.up(AGENT_ID)
                    : com.example.csagent.agent.core.AgentHealth.down(AGENT_ID, "没有可委派的下游智能体");
        } catch (Exception e) {
            return com.example.csagent.agent.core.AgentHealth.down(AGENT_ID, e.getMessage());
        }
    }
}
