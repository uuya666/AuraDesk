package com.example.csagent.agent.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Agent 注册表：Spring 把所有 {@link Agent} 实现注入进来，这里做去重与索引。
 *
 * <p>发现机制就是「实现接口 + @Component」，不需要额外注册表文件，
 * 也不需要改这里——新增 Agent 对框架零侵入。
 *
 * <p>id 重复直接启动失败：路由规则按 id 指目标，静默覆盖会让请求打到意料之外的实现，
 * 这种问题上线后极难排查，不如启动就炸。
 */
@Component
public class AgentRegistry {

    private static final Logger log = LoggerFactory.getLogger(AgentRegistry.class);

    private final Map<String, Agent> agents = new LinkedHashMap<>();

    public AgentRegistry(List<Agent> discovered) {
        List<Agent> sorted = new ArrayList<>(discovered);
        sorted.sort(Comparator.comparingInt(a -> a.descriptor().order()));
        for (Agent agent : sorted) {
            AgentDescriptor descriptor = agent.descriptor();
            if (descriptor == null || descriptor.id() == null || descriptor.id().isBlank()) {
                throw new IllegalStateException("Agent 缺少 descriptor.id：" + agent.getClass().getName());
            }
            Agent previous = agents.putIfAbsent(descriptor.id(), agent);
            if (previous != null) {
                throw new IllegalStateException("Agent id 重复：" + descriptor.id()
                        + "（" + previous.getClass().getSimpleName() + " 与 "
                        + agent.getClass().getSimpleName() + "）");
            }
        }
        log.info("已注册 {} 个智能体：{}", agents.size(), agents.keySet());
    }

    /** 启动完成后统一预热一次；预热失败只告警，不阻止服务启动 */
    @EventListener(ApplicationReadyEvent.class)
    public void initializeAll() {
        AgentContext context = AgentContext.of("bootstrap", "bootstrap", null, null);
        agents.values().forEach(agent -> {
            try {
                agent.initialize(context);
            } catch (Exception e) {
                log.warn("智能体 {} 初始化失败，运行时将按未预热处理：{}",
                        agent.descriptor().id(), e.getMessage());
            }
        });
    }

    public Optional<Agent> find(String agentId) {
        return agentId == null ? Optional.empty() : Optional.ofNullable(agents.get(agentId));
    }

    /** 取不到就抛 NOT_SUPPORTED，让路由层统一转成 FAILED 出参 */
    public Agent require(String agentId) {
        return find(agentId).orElseThrow(() -> AgentException.unsupported(
                "未找到智能体「" + agentId + "」，可用：" + String.join(", ", agents.keySet())));
    }

    public boolean contains(String agentId) {
        return find(agentId).isPresent();
    }

    public List<Agent> all() {
        return List.copyOf(agents.values());
    }

    /** 愿意处理该请求的 Agent，按 order 排好；规则全不命中时用它兜底 */
    public List<Agent> supporting(AgentRequest request) {
        return agents.values().stream().filter(a -> {
            try {
                return a.supports(request);
            } catch (Exception e) {
                return false;
            }
        }).toList();
    }

    public int size() {
        return agents.size();
    }
}
