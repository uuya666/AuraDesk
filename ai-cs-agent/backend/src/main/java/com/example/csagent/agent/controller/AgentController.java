package com.example.csagent.agent.controller;

import com.example.csagent.agent.core.Agent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentHealth;
import com.example.csagent.agent.core.AgentRegistry;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResponse;
import com.example.csagent.agent.dto.RoutingRuleRequest;
import com.example.csagent.agent.routing.RoutingAgent;
import com.example.csagent.agent.routing.RoutingRule;
import com.example.csagent.agent.routing.RoutingRuleRegistry;
import com.example.csagent.agent.vo.AgentInfoVO;
import com.example.csagent.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 通用智能体接口。
 *
 * <p>所有能力共用一个入口 {@code POST /api/agent/invoke}：
 * 调用方不需要知道背后是推荐、知识库还是报表，只管把请求交给路由智能体。
 * 要直达某个模块时传 {@code preferredAgent}，方便调试与灰度。
 */
@Tag(name = "12. 智能体", description = "统一调用入口、智能体清单、路由规则增删查")
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final RoutingAgent routingAgent;
    private final AgentRegistry agentRegistry;
    private final RoutingRuleRegistry ruleRegistry;

    public AgentController(RoutingAgent routingAgent,
                           AgentRegistry agentRegistry,
                           RoutingRuleRegistry ruleRegistry) {
        this.routingAgent = routingAgent;
        this.agentRegistry = agentRegistry;
        this.ruleRegistry = ruleRegistry;
    }

    @Operation(summary = "统一调用",
            description = """
                    交给路由智能体处理：按 preferredAgent → 路由规则 → 默认智能体 → 可用兜底 的顺序选择模块。
                    出参统一为 requestId / agentId / status / answer / data / steps / route；
                    执行失败也返回该结构（success=false），HTTP 仍是 200。""")
    @PostMapping("/invoke")
    public R<AgentResponse> invoke(@Valid @RequestBody AgentRequest request) {
        String requestId = "req-" + UUID.randomUUID().toString().substring(0, 8);
        String traceId = "trace-" + UUID.randomUUID().toString().substring(0, 8);
        AgentContext context = AgentContext.of(requestId, traceId, request.sessionId(), null);
        return R.ok(routingAgent.invoke(request, context));
    }

    @Operation(summary = "智能体清单", description = "已注册的智能体、能力标签与健康状态")
    @GetMapping("/info")
    public R<List<AgentInfoVO>> info() {
        List<AgentInfoVO> list = agentRegistry.all().stream().map(agent -> {
            AgentHealth health = safeHealth(agent);
            return new AgentInfoVO(agent.descriptor().id(), agent.descriptor().name(),
                    agent.descriptor().description(), agent.descriptor().capabilities(),
                    agent.descriptor().order(), health.up(), health.detail());
        }).toList();
        return R.ok(list);
    }

    @Operation(summary = "智能体健康检查", description = "只返回 id → 状态，适合探针轮询")
    @GetMapping("/health")
    public R<Map<String, Object>> health() {
        Map<String, Object> result = new LinkedHashMap<>();
        agentRegistry.all().forEach(agent -> {
            AgentHealth health = safeHealth(agent);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("up", health.up());
            item.put("detail", health.detail());
            result.put(agent.descriptor().id(), item);
        });
        return R.ok(result);
    }

    @Operation(summary = "路由规则列表",
            description = "包含启动时从 application.yml 装载的规则与运行时新增的规则；loadErrors 列出被跳过的无效配置")
    @GetMapping("/routes")
    public R<Map<String, Object>> routes() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rules", ruleRegistry.all());
        result.put("loadErrors", ruleRegistry.loadErrors());
        return R.ok(result);
    }

    @Operation(summary = "新增路由规则",
            description = "立即生效（内存态，重启后以 application.yml 为准）；targetAgent 必须是已注册的智能体")
    @PostMapping("/routes")
    public R<RoutingRule> addRoute(@Valid @RequestBody RoutingRuleRequest request) {
        RoutingRule rule = new RoutingRule(request.id(), request.name(), request.targetAgent(),
                request.priorityOrDefault(), request.enabledOrDefault(), request.keywords(),
                request.regex(), request.description());
        return R.ok(ruleRegistry.add(rule));
    }

    @Operation(summary = "删除路由规则", description = "只删运行时规则；yml 里的规则重启后会恢复")
    @DeleteMapping("/routes/{id}")
    public R<Map<String, Object>> removeRoute(@PathVariable("id") String id) {
        boolean removed = ruleRegistry.remove(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("removed", removed);
        result.put("id", id);
        return R.ok(result);
    }

    private static AgentHealth safeHealth(Agent agent) {
        try {
            return agent.health();
        } catch (Exception e) {
            return AgentHealth.down(agent.descriptor().id(), "健康检查失败：" + e.getMessage());
        }
    }
}
