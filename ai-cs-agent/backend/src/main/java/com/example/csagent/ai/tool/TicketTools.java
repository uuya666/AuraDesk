package com.example.csagent.ai.tool;

import com.example.csagent.ai.trace.ToolTraceStore;
import com.example.csagent.common.Dicts;
import com.example.csagent.knowledge.entity.KnowledgeArticle;
import com.example.csagent.knowledge.service.KnowledgeService;
import com.example.csagent.knowledge.service.KnowledgeVectorService;
import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.service.OrderService;
import com.example.csagent.ticket.dto.TicketCreateRequest;
import com.example.csagent.ticket.entity.Ticket;
import com.example.csagent.ticket.service.TicketService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 暴露给模型的业务工具：查订单、查物流、查知识库、建工单。
 *
 * <p>工具返回的是给模型读的自然语言；查不到时返回「未查询到……」而不是抛异常，
 * 抛异常会中断整轮对话。
 */
@Component
public class TicketTools {

    private static final Logger log = LoggerFactory.getLogger(TicketTools.class);

    /** 给模型看的日期格式：带 T 的 ISO 串虽然模型也懂，但「2026-11-05 10:12」更像人话 */
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final OrderService orderService;
    private final KnowledgeService knowledgeService;
    private final TicketService ticketService;
    private final KnowledgeVectorService knowledgeVectorService;
    private final ToolTraceStore traceStore;
    private final ObjectMapper objectMapper;
    private final String ragMode;

    public TicketTools(OrderService orderService,
                       KnowledgeService knowledgeService,
                       TicketService ticketService,
                       KnowledgeVectorService knowledgeVectorService,
                       ToolTraceStore traceStore,
                       ObjectMapper objectMapper,
                       @Value("${app.ai.rag.mode:vector}") String ragMode) {
        this.orderService = orderService;
        this.knowledgeService = knowledgeService;
        this.ticketService = ticketService;
        this.knowledgeVectorService = knowledgeVectorService;
        this.traceStore = traceStore;
        this.objectMapper = objectMapper;
        this.ragMode = ragMode;
    }

    // 工具 1：查订单
    @Tool(description = """
            根据订单号查询订单详情，包括商品名称、订单金额、订单状态、支付时间。
            当客户询问「我的订单怎么样了 / 我买了什么 / 花了多少钱 / 订单状态」且能提供订单号时调用。
            订单号格式形如 SO20261105001。
            客户只给了商品名（如「我买的咖啡机」）时改用 queryOrderByKeyword。
            """)
    public String queryOrder(
            @ToolParam(description = "订单号，例如 SO20261105001", required = true) String orderNo,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("orderNo", String.valueOf(orderNo)));
        String result;

    // TODO 学习点 ⑤
        // 目标：把订单信息整理成一段中文返回给模型。
        // 1) 查库 -> 2) 状态翻译 -> 3) 拼中文 -> 4) 记轨迹 -> 5) 异常消化成文本
        // 注意：只有「一个出口 + 最后统一 trace」，分支就不会漏记轨迹。
        try {
            OrderInfo order = orderService.findByOrderNo(orderNo);
            if (order == null) {
                result = "未查询到订单号 " + orderNo + " 的记录，请确认订单号是否正确。";
            } else {
                String status = Dicts.label(Dicts.ORDER_STATUS, order.getStatus());
                result = String.format("订单 %s（%s）当前状态为「%s」，支付金额为 %s 元，支付时间为 %s。",
                        order.getOrderNo(),
                        order.getProductName(),
                        status,
                        order.getAmount() == null ? "未知" : order.getAmount().toPlainString(),
                        order.getPayTime() == null ? "暂无（尚未支付）" : order.getPayTime().format(MINUTE));
            }
        } catch (Exception e) {
            // 异常要消化成文本，抛出去会中断整轮对话
            log.error("queryOrder 执行失败, orderNo={}", orderNo, e);
            result = "订单查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "queryOrder", args, result, start);
        return result;
    }

    // 工具 2：查物流
    @Tool(description = """
            根据订单号查询物流轨迹与运单信息，包括快递公司、运单号、当前物流状态和最新轨迹。
            当客户询问「快递到哪了 / 什么时候能到 / 发货了吗」且提供了订单号时调用。
            客户只给了商品名（如「我买的咖啡机到哪了」）时改用 trackLogisticsByKeyword。
            如果需要先确认订单是否存在，可以先调用 queryOrder。
            """)
    public String trackLogistics(
            @ToolParam(description = "订单号，例如 SO20261105001", required = true) String orderNo,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("orderNo", String.valueOf(orderNo)));
        String result;

        try {
            OrderInfo order = orderService.findByOrderNo(orderNo);
            if (order == null) {
                result = "未查询到订单号 " + orderNo + " 的记录，请确认订单号是否正确。";
            } else if (order.getTrackingNo() == null || order.getTrackingNo().isBlank()) {
                result = String.format("订单 %s（%s）当前状态为「%s」，尚未发货，因此还没有物流单号。",
                        order.getOrderNo(), order.getProductName(),
                        Dicts.label(Dicts.ORDER_STATUS, order.getStatus()));
            } else {
                result = String.format(
                        "订单 %s（%s）由%s承运，运单号 %s，物流状态：%s。最新轨迹：%s",
                        order.getOrderNo(),
                        order.getProductName(),
                        order.getLogisticsCompany(),
                        order.getTrackingNo(),
                        Dicts.label(Dicts.LOGISTICS_STATUS, order.getLogisticsStatus()),
                        order.getLogisticsInfo() == null ? "暂无轨迹更新" : order.getLogisticsInfo());
            }
        } catch (Exception e) {
            log.error("trackLogistics 执行失败, orderNo={}", orderNo, e);
            // 异常要消化成文本，抛出去会中断整轮对话
            result = "物流查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "trackLogistics", args, result, start);
        return result;
    }

    // 工具 3：检索知识库（RAG 的雏形）
    @Tool(description = """
            检索公司知识库，获取售后政策、退款规则、物流时效、发票、会员权益、保修政策等业务规则的原文。
            当客户询问「能不能退 / 几天到账 / 怎么开票 / 保修多久」这类规则型问题时调用。
            检索结果是你回答的唯一依据，不要编造知识库里没有的政策。
            """)
    public String searchKnowledge(
            @ToolParam(description = "检索关键词，用客户问题里的核心词，例如「退货 运费」「退款 到账时间」", required = true)
            String keyword,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("keyword", String.valueOf(keyword)));
        String result;

        // 学习点 ⑥：检索走哪条路由 app.ai.rag.mode 决定，失败自动回退到关键词匹配
        try {
            List<String> blocks = useVector()
                    ? vectorBlocks(keyword)
                    : keywordBlocks(keyword);
            // 这句会直接影响模型是否去调 createTicket，别改成「检索失败」
            result = blocks.isEmpty() ? "知识库中没有找到相关资料，建议转人工" : String.join("\n\n", blocks);
        } catch (Exception e) {
            log.error("searchKnowledge 执行失败, keyword={}", keyword, e);
            result = "知识库检索失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "searchKnowledge", args, result, start);
        return result;
    }

    /** 向量模式：拿相似度最高的 K 篇，顺带把分数写进上下文，便于调试检索质量 */
    private List<String> vectorBlocks(String keyword) {
        List<String> blocks = new ArrayList<>();
        for (KnowledgeVectorService.Hit hit : knowledgeVectorService.search(keyword)) {
            blocks.add(String.format("【%s】（相似度 %.2f）\n%s",
                    hit.title(), hit.score(), truncate(hit.content(), 400)));
        }
        return blocks;
    }

    /** 关键词模式：标题/关键词/正文任意一处命中即算 */
    private List<String> keywordBlocks(String keyword) {
        List<KnowledgeArticle> articles = knowledgeService.search(keyword, 3);
        return articles.stream()
                .map(a -> "【" + a.getTitle() + "】\n" + truncate(a.getContent() == null ? "" : a.getContent(), 400))
                .collect(Collectors.toList());
    }

    private boolean useVector() {
        return !"keyword".equalsIgnoreCase(ragMode) && knowledgeVectorService.isReady();
    }

    // 工具 4：查「我的订单」（第 6 阶段作业 3）
    @Tool(description = """
            查询当前客户名下的所有订单（不需要订单号），返回订单号、商品、金额、状态、下单时间。
            当客户问「我最近买了什么 / 我有哪些订单 / 我的订单都怎么样了」时调用。
            客户ID由系统从上下文提供，你不要向模型/用户索取，也不要自己猜。
            """)
    public String queryMyOrders(ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = "{}";
        String result;

        try {
            String customerIdText = contextValue(toolContext, "customerId");
            if (customerIdText == null || customerIdText.isBlank()) {
                // 上下文里没有客户 = 服务端没配好，别让模型去猜
                result = "无法确认当前客户身份，请让客户提供订单号，或转人工客服处理。";
            } else {
                List<OrderInfo> orders = orderService.listByCustomer(Long.valueOf(customerIdText));
                if (orders.isEmpty()) {
                    result = "当前客户名下暂时没有订单记录。";
                } else {
                    int limit = Math.min(orders.size(), 10);
                    StringBuilder builder = new StringBuilder("当前客户共有 " + orders.size() + " 笔订单");
                    builder.append(orders.size() > limit ? "，以下是最近 " + limit + " 笔：" : "：");
                    for (OrderInfo order : orders.subList(0, limit)) {
                        builder.append("\n- ").append(order.getOrderNo())
                                .append("｜").append(order.getProductName())
                                .append("｜").append(money(order.getAmount())).append(" 元")
                                .append("｜").append(Dicts.label(Dicts.ORDER_STATUS, order.getStatus()))
                                .append("｜下单时间 ").append(time(order.getCreatedAt()));
                    }
                    result = builder.toString();
                }
            }
        } catch (Exception e) {
            log.error("queryMyOrders 执行失败", e);
            result = "订单查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "queryMyOrders", args, result, start);
        return result;
    }

    // 工具 4.1：按订单号或商品名查订单
    @Tool(description = """
            按「订单号或商品名」查询订单详情（商品名称、金额、状态、支付时间）。
            当客户说「我买的咖啡机 / 我的订单」但没报订单号、只给了商品名时调用本工具，
            内部会先按订单号精确匹配、查不到再按商品名在当前客户名下模糊匹配最近一笔。
            客户ID由系统从上下文提供，你不要向模型/用户索取。
            """)
    public String queryOrderByKeyword(
            @ToolParam(description = "订单号或商品名，例如 SO20261105001 或「咖啡机」", required = true) String keyword,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("keyword", String.valueOf(keyword)));
        String result;

        try {
            String customerIdText = contextValue(toolContext, "customerId");
            Long customerId = (customerIdText == null || customerIdText.isBlank())
                    ? null : Long.valueOf(customerIdText);
            OrderInfo order = orderService.findByKeyword(customerId, keyword);
            if (order == null) {
                result = "没有找到与「" + keyword + "」相关的订单，请确认订单号或商品名是否正确。";
            } else {
                String status = Dicts.label(Dicts.ORDER_STATUS, order.getStatus());
                result = String.format("订单 %s（%s）当前状态为「%s」，支付金额为 %s 元，支付时间为 %s。",
                        order.getOrderNo(),
                        order.getProductName(),
                        status,
                        order.getAmount() == null ? "未知" : order.getAmount().toPlainString(),
                        order.getPayTime() == null ? "暂无（尚未支付）" : order.getPayTime().format(MINUTE));
            }
        } catch (Exception e) {
            log.error("queryOrderByKeyword 执行失败, keyword={}", keyword, e);
            result = "订单查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "queryOrderByKeyword", args, result, start);
        return result;
    }

    // 工具 4.2：按订单号或商品名查物流
    @Tool(description = """
            按「订单号或商品名」查询物流轨迹与运单信息（快递公司、运单号、物流状态、最新轨迹）。
            当客户问「我的包裹 / 咖啡机到哪了」但只给了商品名、没报订单号时调用本工具。
            客户ID由系统从上下文提供，你不要向模型/用户索取。
            """)
    public String trackLogisticsByKeyword(
            @ToolParam(description = "订单号或商品名，例如 SO20261105001 或「咖啡机」", required = true) String keyword,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("keyword", String.valueOf(keyword)));
        String result;

        try {
            String customerIdText = contextValue(toolContext, "customerId");
            Long customerId = (customerIdText == null || customerIdText.isBlank())
                    ? null : Long.valueOf(customerIdText);
            OrderInfo order = orderService.findByKeyword(customerId, keyword);
            if (order == null) {
                result = "没有找到与「" + keyword + "」相关的订单，请确认订单号或商品名是否正确。";
            } else if (order.getTrackingNo() == null || order.getTrackingNo().isBlank()) {
                result = String.format("订单 %s（%s）当前状态为「%s」，尚未发货，因此还没有物流单号。",
                        order.getOrderNo(), order.getProductName(),
                        Dicts.label(Dicts.ORDER_STATUS, order.getStatus()));
            } else {
                result = String.format(
                        "订单 %s（%s）由%s承运，运单号 %s，物流状态：%s。最新轨迹：%s",
                        order.getOrderNo(),
                        order.getProductName(),
                        order.getLogisticsCompany(),
                        order.getTrackingNo(),
                        Dicts.label(Dicts.LOGISTICS_STATUS, order.getLogisticsStatus()),
                        order.getLogisticsInfo() == null ? "暂无轨迹更新" : order.getLogisticsInfo());
            }
        } catch (Exception e) {
            log.error("trackLogisticsByKeyword 执行失败, keyword={}", keyword, e);
            result = "物流查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "trackLogisticsByKeyword", args, result, start);
        return result;
    }

    // 工具 5：创建工单（写操作，Agent 真正「办事」的地方）
    @Tool(description = """
            为客户创建人工客服工单，创建成功后返回工单号。
            仅当满足以下任一条件时调用：
              1) 客户明确要求转人工 / 投诉；
              2) 知识库没有答案，你无法解决；
              3) 涉及退款审核、赔偿、商品质量问题等必须人工处理的场景。
            创建前请先向客户确认问题描述，工单标题不超过 30 字。
            """)
    public String createTicket(
            @ToolParam(description = "客户ID（系统已在上下文中提供，直接用提示词里的客户ID）", required = true) Long customerId,
            @ToolParam(description = "工单标题，不超过 30 字", required = true) String title,
            @ToolParam(description = "问题描述，尽量包含订单号、客户诉求、已尝试的处理", required = true) String content,
            @ToolParam(description = "分类：ORDER / LOGISTICS / REFUND / PRODUCT / OTHER", required = true) String category,
            @ToolParam(description = "优先级：LOW / MEDIUM / HIGH / URGENT", required = true) String priority,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of(
                "customerId", String.valueOf(customerId),
                "title", String.valueOf(title),
                "category", String.valueOf(category),
                "priority", String.valueOf(priority)));

        // 学习点 ⑦：非法枚举值先降级，别让模型的一个错值把整轮对话搞挂
        String result;
        try {
            String safeCategory = Dicts.contains(Dicts.TICKET_CATEGORY, category) ? category : "OTHER";
            String safePriority = Dicts.contains(Dicts.TICKET_PRIORITY, priority) ? priority : "MEDIUM";
            // title 超过列宽（120）会写库失败，先截断
            String safeTitle = title == null ? "" : (title.length() > 120 ? title.substring(0, 120) : title);
            // conversationId 模型不知道，从工具上下文取，不能让它编
            String conversationId = contextValue(toolContext, "conversationId");
            TicketCreateRequest request = new TicketCreateRequest(
                    customerId, safeTitle, content, safeCategory, safePriority, conversationId, null);
            Ticket ticket = ticketService.create(request);
            result = String.format("工单创建成功，工单号 %s（分类：%s，优先级：%s），客服会在 2 小时内联系您。",
                    ticket.getTicketNo(),
                    Dicts.label(Dicts.TICKET_CATEGORY, ticket.getCategory()),
                    Dicts.label(Dicts.TICKET_PRIORITY, ticket.getPriority()));
        } catch (Exception e) {
            log.error("createTicket 执行失败, customerId={}, title={}", customerId, title, e);
            result = "创建工单失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }
        trace(toolContext, "createTicket", args, result, start);
        return result;
    }

    // 以下为辅助方法，无需修改

    /** 记录一条工具轨迹；traceId 由 AgentService 通过 .toolContext(...) 传入 */
    private void trace(ToolContext toolContext, String tool, String args, String result, long start) {
        String traceId = contextValue(toolContext, "traceId");
        traceStore.record(traceId, tool, args, truncate(result, 500), System.currentTimeMillis() - start);
    }

    /** 金额给模型看时统一两位小数、不带千分位 */
    private String money(BigDecimal amount) {
        return amount == null ? "未知" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** 时间给模型看时去掉 ISO 里的 T */
    private String time(LocalDateTime dateTime) {
        return dateTime == null ? "未知" : dateTime.format(MINUTE);
    }

    /**
     * 读请求级上下文（不会发给模型）。
     *
     * <p>工具参数是「模型要填的业务数据」，上下文是「服务端自己知道的事」：
     * traceId、当前会话ID 这类信息模型不知道，也不该让它编，走 ToolContext 最安全。
     */
    private String contextValue(ToolContext toolContext, String key) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object value = toolContext.getContext().get(key);
        return value == null ? null : String.valueOf(value);
    }

    private String toJson(Object value) {        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }

    /** 供 GET /api/ai/tools 使用：反射出所有 @Tool 方法名，便于前端展示「AI 会什么」 */
    public static List<String> toolNames() {
        return java.util.Arrays.stream(TicketTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(java.lang.reflect.Method::getName)
                .sorted()
                .collect(Collectors.toList());
    }
}
