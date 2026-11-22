package com.example.csagent.chat.controller;

import com.example.csagent.ai.dto.ChatRequest;
import com.example.csagent.ai.service.AgentService;
import com.example.csagent.ai.trace.ToolTrace;
import com.example.csagent.ai.trace.ToolTraceStore;
import com.example.csagent.ai.vo.ChatReplyVO;
import com.example.csagent.chat.entity.ChatMessage;
import com.example.csagent.chat.entity.Conversation;
import com.example.csagent.chat.service.ChatMetricsService;
import com.example.csagent.chat.service.ConversationService;
import com.example.csagent.chat.vo.ChatMetricsVO;
import com.example.csagent.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDate;
import java.util.List;

/** 对话接口：以流式为主，conversationId 贯穿多轮。 */
@Tag(name = "01. 对话", description = "AI 客服对话：流式、同步、会话历史、工具轨迹")
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final AgentService agentService;
    private final ConversationService conversationService;
    private final ToolTraceStore traceStore;
    private final ChatMetricsService chatMetricsService;

    public ChatController(AgentService agentService,
                          ConversationService conversationService,
                          ToolTraceStore traceStore,
                          ChatMetricsService chatMetricsService) {
        this.agentService = agentService;
        this.conversationService = conversationService;
        this.traceStore = traceStore;
        this.chatMetricsService = chatMetricsService;
    }

    @Operation(summary = "流式对话（SSE）",
            description = """
                    返回 text/event-stream，事件类型：meta / tool / delta / done / error。
                    data 均为单行 JSON。前端需按行解析，详见 docs/03-接口文档.md。
                    多轮上下文按 conversationId 从 SPRING_AI_CHAT_MEMORY 取，重启服务不丢；不传则新建会话。
                    """)
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        return agentService.chatStream(request);
    }

    @Operation(summary = "同步对话",
            description = "一次性返回完整回答，便于对比流式实现。与流式接口共用同一份记忆（同一个 conversationId 可交替调用）")
    @PostMapping
    public R<ChatReplyVO> chat(@Valid @RequestBody ChatRequest request) {
        return R.ok(agentService.chat(request));
    }

    @Operation(summary = "停止生成",
            description = "按 traceId 取消正在进行的流式对话：上游订阅被 dispose，SSE 补发一个 canceled 事件（已生成的部分仍会落库）")
    @PostMapping("/stream/{traceId}/cancel")
    public R<Boolean> cancel(@PathVariable("traceId") String traceId) {
        return R.ok(agentService.cancelStream(traceId));
    }

    @Operation(summary = "客户会话列表", description = "按客户查询历史会话，按更新时间倒序")
    @GetMapping("/conversations")
    public R<List<Conversation>> conversations(@RequestParam("customerId") Long customerId) {
        return R.ok(conversationService.listByCustomer(customerId));
    }

    @Operation(summary = "会话消息历史", description = "按时间正序返回该会话的全部消息")
    @GetMapping("/conversations/{conversationId}/messages")
    public R<List<ChatMessage>> messages(@PathVariable("conversationId") String conversationId) {
        return R.ok(conversationService.messages(conversationId));
    }

    @Operation(summary = "删除会话",
            description = "同时清除 chat_message 消息、conversation 记录，以及 SPRING_AI_CHAT_MEMORY 中该会话的模型记忆")
    @DeleteMapping("/conversations/{conversationId}")
    public R<Void> clear(@PathVariable("conversationId") String conversationId) {
        conversationService.clear(conversationId);
        return R.ok();
    }

    @Operation(summary = "清空客户全部会话",
            description = "删除指定客户的 conversation、chat_message 记录，并清除每个会话对应的模型记忆；返回删除数量")
    @DeleteMapping("/conversations")
    public R<Integer> clearAll(@RequestParam("customerId") Long customerId) {
        return R.ok(conversationService.clearAllByCustomer(customerId));
    }

    @Operation(summary = "查询某轮的工具调用轨迹", description = "traceId 来自流式事件的 meta 或同步返回")
    @GetMapping("/traces/{traceId}")
    public R<List<ToolTrace>> traces(@PathVariable("traceId") String traceId) {
        return R.ok(traceStore.get(traceId));
    }

    @Operation(summary = "会话指标按天统计",
            description = "按日期聚合工具调用次数、AI 总耗时与总 token，供右侧「查询」按钮画曲线图。日期不传默认近 14 天，区间上限 92 天")
    @GetMapping("/metrics/daily")
    public R<ChatMetricsVO> metricsDaily(
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return R.ok(chatMetricsService.daily(startDate, endDate));
    }
}
