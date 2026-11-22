package com.example.csagent.ai.controller;

import com.example.csagent.ai.dto.AnalyzeRequest;
import com.example.csagent.ai.model.TicketAnalysis;
import com.example.csagent.ai.service.AgentService;
import com.example.csagent.ai.tool.TicketTools;
import com.example.csagent.ai.tool.WeatherTools;
import com.example.csagent.ai.vo.AiHealthVO;
import com.example.csagent.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** AI 元信息接口：连通性、工具清单、结构化分析。 */
@Tag(name = "06. AI 元信息", description = "模型连通性、工具清单、工单智能归类")
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AgentService agentService;

    public AiController(AgentService agentService) {
        this.agentService = agentService;
    }

    @Operation(summary = "模型连通性检查",
            description = "发一条最小请求；status=UP 表示 Key、base-url、model 均正确。失败时 HTTP 仍为 200，看 data.status")
    /**
     * 模型连通性检查
     * 发一条最小请求；status=UP 表示 Key、base-url、model 均正确。失败时 HTTP 仍为 200，看 data.status
     */

    @GetMapping("/health")
    public R<AiHealthVO> health() {
        return R.ok(agentService.health());
    }
    /**
     * AI 可用工具清单
     * 反射各工具类上的 @Tool 方法，合并后供前端展示
     */
    @Operation(summary = "AI 可用工具清单", description = "反射 TicketTools / WeatherTools 上的 @Tool 方法，合并去重后返回")
    @GetMapping("/tools")
    public R<List<String>> tools() {
        List<String> names = new java.util.ArrayList<>(TicketTools.toolNames());
        names.addAll(WeatherTools.toolNames());
        return R.ok(names.stream().distinct().sorted().toList());
    }
    /**
     * 工单智能归类
     * 输入一段问题描述，返回结构化结果：category / priority / title / summary（由 LLM 结构化输出）
     */

    @Operation(summary = "工单智能归类",
            description = "输入一段问题描述，返回结构化结果：category / priority / title / summary（由 LLM 结构化输出）")
    @PostMapping("/analyze")
    public R<TicketAnalysis> analyze(@Valid @RequestBody AnalyzeRequest request) {
        return R.ok(agentService.analyze(request.content()));
    }
}
