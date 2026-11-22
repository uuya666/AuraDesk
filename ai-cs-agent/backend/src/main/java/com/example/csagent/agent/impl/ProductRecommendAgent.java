package com.example.csagent.agent.impl;

import com.example.csagent.agent.core.AbstractAgent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.core.AgentStep;
import com.example.csagent.recommend.dto.ProductNeedRequest;
import com.example.csagent.recommend.service.ProductAdvisorService;
import com.example.csagent.recommend.vo.ProductMatchVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 商品推荐处理模块：把客户原话交给已有的推荐智能体，再把结果转成统一出参。
 *
 * <p>刻意不在这里重写解析 / 检索逻辑——推荐链路（需求解析 → pgvector 召回 → 约束打分）
 * 已经在 {@code recommend} 包里做过验证，Agent 只是把它接进通用协议，
 * 避免同一套业务规则出现两份实现。
 */
@Component
public class ProductRecommendAgent extends AbstractAgent {

    public static final String AGENT_ID = "product-advisor";

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "商品推荐",
            "按自然语言需求检索商品库，返回商品名称、核心属性、推荐理由与匹配度",
            List.of("product.recommend", "product.search"), 20);

    private final ProductAdvisorService advisorService;

    public ProductRecommendAgent(ProductAdvisorService advisorService) {
        this.advisorService = advisorService;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
        int topK = parseTopK(request.param("topK"));
        long start = System.currentTimeMillis();

        ProductRecommendVO result = advisorService.recommend(
                new ProductNeedRequest(request.text(), topK));

        steps.add(AgentStep.ok("需求解析与检索",
                result.need().summary() + "；候选 " + result.total() + " 件", System.currentTimeMillis() - start));
        if (result.degraded()) {
            steps.add(AgentStep.fail("降级", result.notice(), 0));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", result.status());
        data.put("notice", result.notice());
        data.put("need", result.need());
        data.put("suggestions", result.suggestions());
        data.put("items", result.items());
        data.put("total", result.total());

        return new AgentResult(answerOf(result), data, List.copyOf(steps), null);
    }

    /** 把结构化推荐结果说成人话：列表页直接展示，也方便语音/IM 渠道复用 */
    private String answerOf(ProductRecommendVO result) {
        StringBuilder sb = new StringBuilder();
        switch (result.status()) {
            case "OK" -> sb.append("按您的要求找到 ").append(result.total()).append(" 件商品：");
            case "RELAXED" -> sb.append("严格条件下没有完全匹配的，放宽后找到 ")
                    .append(result.total()).append(" 件，供您参考：");
            case "EMPTY" -> sb.append("没有找到符合条件的商品。");
            case "DEGRADED" -> sb.append("语义检索暂不可用，已按关键词找到 ")
                    .append(result.total()).append(" 件，可能不够精准：");
            default -> sb.append("智能导购暂时不可用。");
        }

        if (!result.items().isEmpty()) {
            sb.append('\n');
            int index = 1;
            for (ProductMatchVO item : result.items()) {
                sb.append(index++).append(". ").append(item.name())
                        .append("（").append(item.priceText()).append("，匹配度 ").append(item.matchPercent()).append("%）");
                if (!item.reasons().isEmpty()) {
                    sb.append(" —— ").append(item.reasons().get(0));
                }
                sb.append('\n');
            }
        }

        if (!result.notice().isBlank() && !"OK".equals(result.status())) {
            sb.append(result.notice());
        }
        if (!result.suggestions().isEmpty()) {
            sb.append("\n可以试试：").append(String.join("；", result.suggestions()));
        }
        return sb.toString().trim();
    }

    private static int parseTopK(String value) {
        if (value == null || value.isBlank()) {
            return 3;
        }
        try {
            return Math.min(Math.max(Integer.parseInt(value.trim()), 1), 10);
        } catch (NumberFormatException e) {
            return 3;
        }
    }
}
