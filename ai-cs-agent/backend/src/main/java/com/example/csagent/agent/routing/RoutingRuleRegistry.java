package com.example.csagent.agent.routing;

import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 路由规则库：启动时装载 YAML，运行时可增删。
 *
 * <p>为什么放内存而不是建表：规则量级是几十条，改动频率低，读写都在请求路径上，
 * 走 DB 每来一个请求就查一次不划算。运行期新增的规则重启即失效——
 * 要长期生效，把它写进 {@code application.yml} 的 {@code app.agent.routing.rules}，
 * 或者把本类换成 DB 实现（接口没变，注入方无感）。
 */
@Component
public class RoutingRuleRegistry {

    private static final Logger log = LoggerFactory.getLogger(RoutingRuleRegistry.class);

    /**
     * 保持插入顺序：同分时先声明的优先，路由结果才可复现。
     * 不能用 ConcurrentHashMap——它不保证迭代顺序，等于把「先声明先赢」变成随机。
     * 规则量级只有几十条、写操作极少，用 LinkedHashMap + 同步足够，没必要上并发容器。
     */
    private final Map<String, RoutingRule> rules = new LinkedHashMap<>();

    private final List<String> loadErrors = new ArrayList<>();
    private final RoutingProperties properties;

    /**
     * 必须用 ObjectProvider 延迟取：AgentRegistry 的构造依赖全部 Agent（含 RoutingAgent），
     * 而 RoutingAgent 又依赖本类，直接注入会形成构造器循环依赖，Spring 起不来。
     */
    private final ObjectProvider<AgentRegistry> agentRegistryProvider;

    public RoutingRuleRegistry(RoutingProperties properties, ObjectProvider<AgentRegistry> agentRegistryProvider) {
        this.properties = properties;
        this.agentRegistryProvider = agentRegistryProvider;
        loadFromProperties();
    }

    private void loadFromProperties() {
        for (RoutingProperties.Rule rule : properties.getRules()) {
            try {
                RoutingRule converted = new RoutingRule(rule.getId(), rule.getName(), rule.getTarget(),
                        rule.getPriority(), rule.isEnabled(), rule.getKeywords(), rule.getRegex(),
                        rule.getDescription());
                // 启动阶段 AgentRegistry 可能尚未完成构造，这里只做基础校验；
                // 目标是否存在由 RoutingRuleEngine 决策时再确认
                validateBasics(converted);
                rules.put(converted.id(), converted);
            } catch (RuntimeException e) {
                // 单条配置错误只跳过，不影响其他规则与服务启动
                loadErrors.add(rule.getId() + "：" + e.getMessage());
                log.warn("路由规则配置无效，已跳过（id={}）：{}", rule.getId(), e.getMessage());
            }
        }
        log.info("已加载 {} 条路由规则，默认 Agent={}", rules.size(), properties.getDefaultAgent());
    }

    public synchronized List<RoutingRule> all() {
        return List.copyOf(new LinkedHashMap<>(rules).values());
    }

    public List<RoutingRule> enabled() {
        return all().stream().filter(RoutingRule::enabled).toList();
    }

    public synchronized Optional<RoutingRule> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(rules.get(id));
    }

    /**
     * 运行时新增 / 覆盖规则。
     *
     * @throws AgentException 目标 Agent 不存在或路由成环时
     */
    public synchronized RoutingRule add(RoutingRule rule) {
        validate(rule);
        rules.put(rule.id(), rule);
        log.info("路由规则已生效：{} → {}（priority={}）", rule.id(), rule.targetAgent(), rule.priority());
        return rule;
    }

    public synchronized boolean remove(String id) {
        boolean removed = rules.remove(id) != null;
        if (removed) {
            log.info("路由规则已删除：{}", id);
        }
        return removed;
    }

    public synchronized List<String> loadErrors() {
        return List.copyOf(loadErrors);
    }

    /** 运行时新增才做的完整校验：目标 Agent 必须存在 */
    public void validate(RoutingRule rule) {
        validateBasics(rule);
        AgentRegistry agentRegistry = agentRegistryProvider.getObject();
        if (!agentRegistry.contains(rule.targetAgent())) {
            throw AgentException.invalidInput("规则 " + rule.id() + " 指向不存在的 Agent："
                    + rule.targetAgent() + "，可用：" + agentIds(agentRegistry));
        }
    }

    /** 基础校验：不依赖 AgentRegistry，启动装载时也能用 */
    private void validateBasics(RoutingRule rule) {
        if (rule == null) {
            throw AgentException.invalidInput("规则不能为空");
        }
        if (rule.id() == null || rule.id().isBlank()) {
            throw AgentException.invalidInput("规则 id 不能为空");
        }
        if (rule.targetAgent() == null || rule.targetAgent().isBlank()) {
            throw AgentException.invalidInput("规则 " + rule.id() + " 缺少 targetAgent");
        }
        if (RoutingAgent.AGENT_ID.equals(rule.targetAgent())) {
            // 路由到自己会无限递归：一个请求进来又被路由一次
            throw AgentException.invalidInput("规则不能指向路由智能体本身（" + RoutingAgent.AGENT_ID + "）");
        }
        if (rule.keywords().isEmpty() && rule.regex() == null) {
            throw AgentException.invalidInput("规则 " + rule.id() + " 至少要有一个关键词或正则");
        }
    }

    private String agentIds(AgentRegistry agentRegistry) {
        return String.join(", ", agentRegistry.all().stream().map(a -> a.descriptor().id()).toList());
    }
}
