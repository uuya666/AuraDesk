package com.example.csagent.agent.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 模板基类：把「校验 → 执行 → 计时 → 异常转 FAILED」收在一处。
 *
 * <p>没有它，每个实现都要写一遍 try/catch，且很容易有人忘了 catch，
 * 结果一个下游超时就把 500 抛到前端，违反了「统一异常处理」的约定。
 *
 * <p>子类只实现 {@link #doInvoke}，返回业务结果即可。
 */
public abstract class AbstractAgent implements Agent {

    private static final Logger log = LoggerFactory.getLogger(AbstractAgent.class);

    @Override
    public final AgentResponse invoke(AgentRequest request, AgentContext context) {
        long start = System.currentTimeMillis();
        // 可变列表：子类要往里追加步骤，不能传 List.of()
        List<AgentStep> steps = new ArrayList<>();
        AgentContext ctx = context == null ? AgentContext.of("adhoc", "adhoc", null, null) : context;
        try {
            validate(request);
            AgentResult result = doInvoke(request, ctx, steps);
            return AgentResponse.of(ctx.requestId(), descriptor(), result,
                    System.currentTimeMillis() - start);
        } catch (AgentException e) {
            log.warn("智能体 {} 执行失败：{} {}", descriptor().id(), e.errorCode().code(), e.getMessage());
            if (e.errorCode() != AgentErrorCode.INVALID_INPUT) {
                steps.add(AgentStep.fail("执行", e.getMessage(), System.currentTimeMillis() - start));
            }
            return AgentResponse.failed(ctx.requestId(), descriptor(), e.errorCode(), e.getMessage(),
                    steps, System.currentTimeMillis() - start);
        } catch (Exception e) {
            // 兜底：任何未预期异常都不能让调用方拿到 500 堆栈
            log.error("智能体 {} 未预期异常", descriptor().id(), e);
            steps.add(AgentStep.fail("执行", brief(e.getMessage()), System.currentTimeMillis() - start));
            return AgentResponse.failed(ctx.requestId(), descriptor(), AgentErrorCode.INTERNAL,
                    "处理失败，请稍后重试", steps, System.currentTimeMillis() - start);
        }
    }

    /** 默认只校验非空；有额外必填参数（如日期格式）的子类可以覆写 */
    protected void validate(AgentRequest request) {
        if (request == null || request.text().isEmpty()) {
            throw AgentException.invalidInput("输入不能为空");
        }
    }

    /**
     * 真正干活。
     *
     * @param steps 可直接 append，框架会把它们带进出参
     */
    protected abstract AgentResult doInvoke(AgentRequest request, AgentContext context,
                                            List<AgentStep> steps);

    protected static String brief(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 160 ? value.substring(0, 160) + "…" : value;
    }
}
