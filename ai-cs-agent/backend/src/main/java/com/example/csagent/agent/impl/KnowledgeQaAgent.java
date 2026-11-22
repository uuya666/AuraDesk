package com.example.csagent.agent.impl;

import com.example.csagent.agent.core.AbstractAgent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.core.AgentStep;
import com.example.csagent.knowledge.service.KnowledgeVectorService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库问答模块：政策、规则、售后流程这类「有标准答案」的问题走这里。
 *
 * <p>只做检索 + 摘录，不让模型自由发挥：知识库是客服对外的承诺，
 * 一旦模型改写金额/时效，客诉时说不清。需要润色时由上层再调模型，
 * 但答案的事实来源必须能指回某一篇文章。
 */
@Component
public class KnowledgeQaAgent extends AbstractAgent {

    public static final String AGENT_ID = "knowledge-qa";

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "知识库问答",
            "检索知识库文章并摘录原文，回答退货、保修、发票等政策类问题",
            List.of("knowledge.search", "policy.answer"), 10);

    private final KnowledgeVectorService knowledgeVectorService;

    public KnowledgeQaAgent(KnowledgeVectorService knowledgeVectorService) {
        this.knowledgeVectorService = knowledgeVectorService;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
        long start = System.currentTimeMillis();
        List<KnowledgeVectorService.Hit> hits = knowledgeVectorService.search(request.text());
        steps.add(AgentStep.ok("知识库检索", "命中 " + hits.size() + " 篇", System.currentTimeMillis() - start));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("hits", hits);
        data.put("hitCount", hits.size());

        if (hits.isEmpty() || !knowledgeVectorService.isReady()) {
            steps.add(AgentStep.fail("检索结果", "知识库无命中或索引未就绪", 0));
            return new AgentResult(
                    "知识库里没有找到相关规定。为避免给错信息，建议转人工客服确认。",
                    data, List.copyOf(steps), null);
        }

        KnowledgeVectorService.Hit top = hits.get(0);
        String excerpt = top.content() == null ? "" : top.content().replaceAll("\\s+", " ").trim();
        if (excerpt.length() > 220) {
            excerpt = excerpt.substring(0, 220) + "…";
        }

        StringBuilder answer = new StringBuilder();
        answer.append("根据知识库《").append(top.title()).append("》：").append(excerpt);
        if (hits.size() > 1) {
            answer.append("\n相关条款：");
            answer.append(String.join("、", hits.stream().skip(1)
                    .map(h -> "《" + h.title() + "》").toList()));
        }

        return new AgentResult(answer.toString(), data, List.copyOf(steps), null);
    }

    @Override
    public com.example.csagent.agent.core.AgentHealth health() {
        return knowledgeVectorService.isReady()
                ? com.example.csagent.agent.core.AgentHealth.up(AGENT_ID)
                : com.example.csagent.agent.core.AgentHealth.down(AGENT_ID, "知识库向量索引未就绪");
    }
}
