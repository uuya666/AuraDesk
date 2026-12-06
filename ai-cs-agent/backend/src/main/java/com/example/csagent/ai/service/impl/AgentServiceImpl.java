package com.example.csagent.ai.service.impl;

import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResponse;
import com.example.csagent.agent.impl.ProductOrderAgent;
import com.example.csagent.ai.dto.ChatRequest;
import com.example.csagent.ai.model.TicketAnalysis;
import com.example.csagent.ai.service.AgentService;
import com.example.csagent.ai.support.StreamSessionRegistry;
import com.example.csagent.ai.support.TicketAnalysisSanitizer;
import com.example.csagent.ai.trace.ToolTrace;
import com.example.csagent.ai.trace.ToolTraceStore;
import com.example.csagent.ai.vo.AiHealthVO;
import com.example.csagent.ai.vo.ChatAdvisorVO;
import com.example.csagent.ai.vo.ChatReplyVO;
import com.example.csagent.ai.vo.TokenUsageVO;
import com.example.csagent.chat.entity.Conversation;
import com.example.csagent.chat.service.ConversationService;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.config.AiConfig;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.recommend.dto.ProductNeedRequest;
import com.example.csagent.recommend.service.ProductAdvisorService;
import com.example.csagent.recommend.support.AdvisorNarrative;
import com.example.csagent.recommend.vo.ProductRecommendVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.example.csagent.ai.support.ChatClientHolder;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Agent 对话编排：同步对话、SSE 流式对话、结构化分诊与连通性检查。
 *
 * <p>工具调用循环由 Spring AI 接管，这里只负责上下文组装、落库与推送。
 */
@Service
public class AgentServiceImpl implements AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    /** 落库的「本轮工具方法名」最大长度，与 chat_message.tool_names 列宽对应 */
    private static final int MAX_TOOL_NAMES_LENGTH = 500;

    /** 工单分诊提示词：只输出结构化结果，由 BeanOutputConverter 自动转成对象 */
    private static final String ANALYZE_PROMPT = """
            你是电商客服工单的分诊助手。请阅读客户的问题描述，输出结构化的工单要素。
            要求：
            1. category 只能取 ORDER / LOGISTICS / REFUND / PRODUCT / OTHER；
            2. priority 只能取 LOW / MEDIUM / HIGH / URGENT，涉及资金损失、投诉、情绪激动取 HIGH 或 URGENT；
            3. title 不超过 30 字，概括客户核心诉求；
            4. summary 不超过 100 字，保留订单号等关键信息。
            只输出结构化结果，不要解释，不要输出 markdown。
            """;

    private final ChatClientHolder chatClientHolder;
    private final ConversationService conversationService;
    private final CustomerService customerService;
    private final ToolTraceStore traceStore;
    private final StreamSessionRegistry streamSessions;
    private final ObjectMapper objectMapper;
    private final ProductAdvisorService productAdvisorService;
    private final ProductOrderAgent productOrderAgent;
    private final ChatMemory chatMemory;
    private final long streamTimeoutMs;

    public AgentServiceImpl(ChatClientHolder chatClientHolder,
                        ConversationService conversationService,
                        CustomerService customerService,
                        ToolTraceStore traceStore,
                        StreamSessionRegistry streamSessions,
                        ObjectMapper objectMapper,
                        ProductAdvisorService productAdvisorService,
                        ProductOrderAgent productOrderAgent,
                        ChatMemory chatMemory,
                        @Value("${app.ai.stream-timeout-ms:180000}") long streamTimeoutMs) {
        this.chatClientHolder = chatClientHolder;
        this.conversationService = conversationService;
        this.customerService = customerService;
        this.traceStore = traceStore;
        this.streamSessions = streamSessions;
        this.objectMapper = objectMapper;
        this.productAdvisorService = productAdvisorService;
        this.productOrderAgent = productOrderAgent;
        this.chatMemory = chatMemory;
        this.streamTimeoutMs = streamTimeoutMs;
    }

    private ChatClient chatClient() {
        return chatClientHolder.get();
    }

    // 同步对话
    @Override
    public ChatReplyVO chat(ChatRequest request) {
        Conversation conversation = conversationService.ensure(
                request.customerId(), request.conversationId(), request.message());
        String conversationId = conversation.getConversationId();
        String traceId = newTraceId();
        Customer customer = customerService.require(request.customerId());

        conversationService.saveMessage(conversationId, "user", request.message(), traceId, null);
        long start = System.currentTimeMillis();

        // 导购轮次：走商品推荐 / 购买方案，不经过大模型（结果要可复现，不能被措辞改写）
        if (request.advisor()) {
            try {
                AdvisorTurn turn = advisorTurn(request, conversationId);
                long cost = System.currentTimeMillis() - start;
                conversationService.saveMessage(conversationId, "assistant", turn.answer(), traceId, (int) cost);
                rememberAdvisorTurn(conversationId, request.message(), turn.answer());
                return new ChatReplyVO(conversationId, traceId, turn.answer(), cost,
                        List.of(), null, turn.payload());
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                log.error("导购轮次失败, conversationId={}", conversationId, e);
                throw new BizException(ErrorCode.AI_UNAVAILABLE, "导购服务调用失败：" + brief(e.getMessage()), e);
            }
        }

        try {
            // TODO 学习点 ②：用 chatResponse() 而非 content()，才能拿到 token 用量
            ChatResponse response = chatClient().prompt()
                    .system(AiConfig.SYSTEM_PROMPT)                                      // 角色与业务边界
                    .user(buildUserMessage(customer, request.message()))                 // 客户身份 + 问题
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))  // 挂上多轮记忆
                    .toolContext(toolContext(traceId, conversationId, customer))         // 轨迹/会话/客户，透传给工具
                    .call()
                    .chatResponse();

            String answer = textOf(response);
            TokenUsageVO usage = usageOf(response);

            long cost = System.currentTimeMillis() - start;
            conversationService.saveMessage(conversationId, "assistant", answer, traceId, (int) cost, usage,
                    traceStore.get(traceId).size(), toolNamesOf(traceId));
            return new ChatReplyVO(conversationId, traceId, answer, cost, traceStore.get(traceId), usage, null);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("同步对话失败, conversationId={}", conversationId, e);
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 调用失败：" + brief(e.getMessage()), e);
        }
    }

    // 流式对话（SSE）
    @Override
    public SseEmitter chatStream(ChatRequest request) {
        Conversation conversation = conversationService.ensure(
                request.customerId(), request.conversationId(), request.message());
        final String conversationId = conversation.getConversationId();
        final String traceId = newTraceId();
        final Customer customer = customerService.require(request.customerId());

        conversationService.saveMessage(conversationId, "user", request.message(), traceId, null);

        // 导购轮次同样走 SSE：先推 meta，再推 advisor（结构化）+ delta（摘要）+ done，
        // 前端拿到的协议和普通对话一致，只是多一个 advisor 事件
        if (request.advisor()) {
            return advisorStream(request, conversationId, customer, traceId);
        }

        final SseEmitter emitter = new SseEmitter(streamTimeoutMs);
        final StringBuffer answer = new StringBuffer();
        final long start = System.currentTimeMillis();
        final AtomicInteger pushedTraceCount = new AtomicInteger(0);
        final AtomicBoolean firstToken = new AtomicBoolean(true);
        final AtomicBoolean canceled = new AtomicBoolean(false);
        final AtomicReference<TokenUsageVO> usageRef = new AtomicReference<>();

        send(emitter, "meta", Map.of(
                "conversationId", conversationId,
                "traceId", traceId,
                "customerName", customer.getName()));

        // 把还没推送过的工具轨迹补发出去：工具先执行、后出字，所以第一次出字时补发刚刚好
        final Runnable flushTraces = () -> {
            List<ToolTrace> traces = traceStore.get(traceId);
            int from = pushedTraceCount.get();
            for (int i = from; i < traces.size(); i++) {
                ToolTrace trace = traces.get(i);
                send(emitter, "tool", Map.of(
                        "tool", trace.tool(),
                        "args", trace.args() == null ? "" : trace.args(),
                        "result", trace.result() == null ? "" : trace.result(),
                        "costMs", trace.costMs()));
            }
            pushedTraceCount.set(traces.size());
        };

        try {
            // TODO 学习点 ③：与同步版本一致，只把 call() 换成 stream()
            Flux<ChatResponse> flux = chatClient().prompt()
                    .system(AiConfig.SYSTEM_PROMPT)
                    .user(buildUserMessage(customer, request.message()))
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .toolContext(toolContext(traceId, conversationId, customer))
                    .stream()
                    .chatResponse();

            Disposable disposable = flux.subscribe(
                    response -> {
                        String chunk = textOf(response);
                        TokenUsageVO usage = usageOf(response);
                        if (usage != null) {
                            usageRef.set(usage);   // 用量只在最后一个（或几个）帧出现，后到的覆盖先到的
                        }
                        if (chunk.isEmpty()) {
                            return;                // 只带 usage 的空帧，不推给前端
                        }
                        if (firstToken.compareAndSet(true, false)) {
                            flushTraces.run();
                        }
                        answer.append(chunk);
                        send(emitter, "delta", Map.of("content", chunk));
                    },
                    error -> {
                        if (canceled.get()) {
                            return;
                        }
                        log.error("流式对话异常, conversationId={}", conversationId, error);
                        flushTraces.run();
                        send(emitter, "error", errorPayload(error));
                        streamSessions.remove(traceId);
                        emitter.complete();
                    },
                    () -> {
                        if (canceled.get()) {
                            return;                 // 用户点了「停止」，收尾由 cancel 回调负责
                        }
                        finishStream(emitter, traceId, conversationId, answer, start, usageRef.get(), flushTraces);
                    });

            // 客户端断开/超时时要取消上游请求，否则会继续烧 token
            emitter.onTimeout(() -> {
                disposable.dispose();
                streamSessions.remove(traceId);
            });
            emitter.onError(throwable -> {
                disposable.dispose();
                streamSessions.remove(traceId);
            });
            emitter.onCompletion(() -> {
                disposable.dispose();
                streamSessions.remove(traceId);
            });

            // 登记这一轮，供 POST /api/chat/stream/{traceId}/cancel 主动停（第 6 阶段作业 7）
            streamSessions.register(traceId, new StreamSessionRegistry.StreamSession(emitter, disposable,
                    () -> {
                        if (!canceled.compareAndSet(false, true)) {
                            return;
                        }
                        long cost = System.currentTimeMillis() - start;
                        String partial = answer.toString();
                        log.info("用户停止生成, traceId={}, 已生成 {} 字", traceId, partial.length());
                        // 已经生成的部分照样落库：用户看到的和他后来能翻到的历史要一致
                        if (!partial.isEmpty()) {
                            conversationService.saveMessage(conversationId, "assistant",
                                    partial, traceId, (int) cost, usageRef.get(), traceStore.get(traceId).size(),
                                    toolNamesOf(traceId));
                        }
                        Map<String, Object> payload = new LinkedHashMap<>();
                        payload.put("traceId", traceId);
                        payload.put("chars", partial.length());
                        payload.put("costMs", cost);
                        send(emitter, "canceled", payload);
                        emitter.complete();
                    }));
        } catch (Exception e) {
            log.error("建立流式对话失败, conversationId={}", conversationId, e);
            send(emitter, "error", errorPayload(e));
            emitter.complete();
        }
        return emitter;
    }

    /** 流正常结束：补发轨迹、落库、推 done 事件 */
    private void finishStream(SseEmitter emitter, String traceId, String conversationId,
                              StringBuffer answer, long start, TokenUsageVO usage, Runnable flushTraces) {
        flushTraces.run();
        long cost = System.currentTimeMillis() - start;
        conversationService.saveMessage(conversationId, "assistant", answer.toString(), traceId,
                (int) cost, usage, traceStore.get(traceId).size(), toolNamesOf(traceId));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("conversationId", conversationId);
        payload.put("traceId", traceId);
        payload.put("costMs", cost);
        payload.put("chars", answer.length());
        payload.put("usage", usage);
        send(emitter, "done", payload);
        streamSessions.remove(traceId);
        emitter.complete();
    }

    /* ---------------- 导购轮次 ----------------
       导购能力原先是一个独立页面，现在并入这里：
       ① 推荐与购买方案都调后端既有实现（ProductAdvisorService / ProductOrderAgent），
          前端不再自己算分、也不再各自拼一套文案；
       ② 事件序列与普通对话一致（meta → advisor → delta → done），
          会话落库、标题生成、历史回放全部复用，不用另开一套接口。 */

    private SseEmitter advisorStream(ChatRequest request, String conversationId, Customer customer, String traceId) {
        final SseEmitter emitter = new SseEmitter(streamTimeoutMs);
        final long start = System.currentTimeMillis();

        send(emitter, "meta", Map.of(
                "conversationId", conversationId,
                "traceId", traceId,
                "customerName", customer.getName()));

        // 推荐里有一次 embedding/模型调用，属于阻塞 IO，放 boundedElastic 上跑，
        // 不占 Web 线程；探针与其它请求照常响应
        Disposable disposable = Mono.fromCallable(() -> advisorTurn(request, conversationId))
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(turn -> {
                    try {
                        send(emitter, "advisor", turn.payload());
                        send(emitter, "delta", Map.of("content", turn.answer()));

                        long cost = System.currentTimeMillis() - start;
                        conversationService.saveMessage(conversationId, "assistant", turn.answer(),
                                traceId, (int) cost);
                        rememberAdvisorTurn(conversationId, request.message(), turn.answer());

                        Map<String, Object> payload = new LinkedHashMap<>();
                        payload.put("conversationId", conversationId);
                        payload.put("traceId", traceId);
                        payload.put("costMs", cost);
                        payload.put("chars", turn.answer().length());
                        payload.put("usage", null);
                        send(emitter, "done", payload);
                    } finally {
                        emitter.complete();
                    }
                }, error -> {
                    log.error("导购轮次失败, conversationId={}", conversationId, error);
                    send(emitter, "error", errorPayload(error));
                    emitter.complete();
                });

        emitter.onTimeout(disposable::dispose);
        emitter.onError(throwable -> disposable.dispose());
        emitter.onCompletion(disposable::dispose);
        return emitter;
    }

    /**
     * 执行一次导购轮次。
     *
     * <p>带 productId 表示「就要这件」，交给 product-order 智能体出购买方案；
     * 否则按原话做商品推荐。两条路都复用已有实现，不在这里重写业务规则。
     */
    private AdvisorTurn advisorTurn(ChatRequest request, String conversationId) {
        if (request.productId() != null) {
            AgentResponse response = productOrderAgent.invoke(new AgentRequest(
                    request.message(),
                    conversationId,
                    null,
                    Map.of("productId", String.valueOf(request.productId())),
                    Map.of("channel", "chat")), null);
            String answer = blankToNull(response.answer()) == null
                    ? "这件商品暂时没法核对，可以换一件再试。" : response.answer();
            // 方案没出来时不要给前端一个空卡片，退化成普通答复
            return new AdvisorTurn(answer, response.success() ? ChatAdvisorVO.purchase(response.data()) : null);
        }

        ProductRecommendVO recommend = productAdvisorService.recommend(
                new ProductNeedRequest(request.message(), null));
        return new AdvisorTurn(AdvisorNarrative.of(recommend), ChatAdvisorVO.recommend(recommend));
    }

    /**
     * 把导购轮次写进会话记忆。
     *
     * <p>导购不走大模型，但客户下一句往往接着问「那有货吗」——不写记忆，
     * 模型就完全不知道上一轮推荐了什么，只能反问，体验断档。
     */
    private void rememberAdvisorTurn(String conversationId, String question, String answer) {
        try {
            chatMemory.add(conversationId, List.of(new UserMessage(question), new AssistantMessage(answer)));
        } catch (Exception e) {
            log.warn("导购轮次写入会话记忆失败, conversationId={}: {}", conversationId, e.getMessage());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** 一次导购轮次的结果：给人看的摘要 + 给前端画卡片的结构化数据 */
    private record AdvisorTurn(String answer, ChatAdvisorVO payload) {
    }

    // 结构化输出：把口语化描述拆成工单要素
    @Override
    public TicketAnalysis analyze(String content) {
        try {
            TicketAnalysis raw = chatClient().prompt()
                    .system(ANALYZE_PROMPT)
                    .user(content)
                    // 记忆 Advisor 仍是默认挂上的，必须给 CONVERSATION_ID；
                    // 每次独立 id，避免上一张工单的描述污染这一次归类。
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, "analyze-" + newTraceId()))
                    .call()
                    .entity(TicketAnalysis.class);
            if (raw == null) {
                throw new BizException(ErrorCode.AI_UNAVAILABLE, "工单智能归类未返回有效结果");
            }
            return TicketAnalysisSanitizer.sanitize(raw);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("工单智能归类失败, content={}", brief(content), e);
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "工单智能归类失败：" + brief(e.getMessage()), e);
        }
    }

    // 连通性检查
    @Override
    public AiHealthVO health() {
        long start = System.currentTimeMillis();
        try {
            String reply = chatClient().prompt()
                    .user("只回复两个字：正常")
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, "system-health-check"))
                    .call()
                    .content();
            return new AiHealthVO("UP", chatClientHolder.model(), System.currentTimeMillis() - start, "模型连通正常，回复：" + brief(reply));
        } catch (Exception e) {
            log.warn("模型连通性检查失败", e);
            return new AiHealthVO("DOWN", chatClientHolder.model(), System.currentTimeMillis() - start,
                    "调用失败：" + brief(e.getMessage()));
        }
    }

    // 主动停止生成
    @Override
    public boolean cancelStream(String traceId) {
        return streamSessions.cancel(traceId);
    }

    // 辅助方法

    /**
     * 请求级上下文，会随 ToolContext 传给每个 @Tool 方法。
     *
     * <p>这里放的都是「模型不知道、也不该编」的信息：本轮 traceId、当前会话、当前客户。
     * 工具需要客户 ID 时从这里取，模型就少了瞎编的机会（第 6 阶段作业 3 用上了 customerId）。
     */
    private Map<String, Object> toolContext(String traceId, String conversationId, Customer customer) {
        return Map.of(
                "traceId", traceId,
                "conversationId", conversationId,
                "customerId", String.valueOf(customer.getId()));
    }

    /**
     * 把客户身份和问题拼成一条用户消息。
     *
     * <p>为什么要把客户ID写进消息里？因为 createTicket 工具需要 customerId 参数，
     * 而模型只能从上下文里拿——不给它，它就会瞎编一个。
     */
    private String buildUserMessage(Customer customer, String message) {
        return "【当前客户】" + customer.getName() + "（客户ID: " + customer.getId()
                + "，等级: " + customer.getLevel() + "）\n"
                + "【用户问题】" + message;
    }

    /** 取一帧里的文本；usage 帧、空帧都没有 result，要防 NPE */
    private String textOf(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    private TokenUsageVO usageOf(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return null;
        }
        return TokenUsageVO.from(response.getMetadata().getUsage());
    }

    private String newTraceId() {
        return "tr-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /**
     * 本轮调用过的工具方法名：按实际调用顺序拼接，重复调用保留（列表里的次数才和
     * 「工具调用总次数」对得上）。超长时按逗号边界截断，不超过列宽。
     *
     * <p>落库到 chat_message.tool_names，供「会话指标统计 → 工具调用」列表聚合
     * 「这段时间用了哪些工具」。没有工具调用时返回 null，数据库里留空。
     */
    private String toolNamesOf(String traceId) {
        List<ToolTrace> traces = traceStore.get(traceId);
        if (traces.isEmpty()) {
            return null;
        }
        StringBuilder joined = new StringBuilder();
        for (ToolTrace trace : traces) {
            String name = trace.tool();
            if (name == null || name.isBlank()) {
                continue;
            }
            if (joined.length() + name.length() + 1 > MAX_TOOL_NAMES_LENGTH) {
                break;
            }
            if (joined.length() > 0) {
                joined.append(',');
            }
            joined.append(name);
        }
        return joined.length() == 0 ? null : joined.toString();
    }

    private Map<String, Object> errorPayload(Throwable error) {
        if (error instanceof BizException biz) {
            return Map.of("code", biz.getCode(), "message", String.valueOf(biz.getMessage()));
        }
        return Map.of("code", ErrorCode.AI_UNAVAILABLE.getCode(),
                "message", "AI 服务异常：" + brief(error.getMessage()));
    }

    /** SSE 推送：data 用 JSON 字符串，保证不会因为换行把事件拆坏 */
    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(objectMapper.writeValueAsString(data)));
        } catch (Exception e) {
            // 客户端已断开时 send 会抛异常，属于正常现象，不往上抛
            log.debug("SSE 推送失败，客户端可能已断开: {}", e.getMessage());
        }
    }

    private String brief(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= 200 ? cleaned : cleaned.substring(0, 200) + "...";
    }
}
