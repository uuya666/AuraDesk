package com.example.csagent.agent.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模板基类：统一校验、计时、异常转 FAILED。
 *
 * <p>这层是「任何 Agent 都不会把 500 抛给前端」的保证，用例要覆盖三条出口：
 * 成功、可预期的业务异常、未预期异常。
 */
class AbstractAgentTest {

    private static final AgentDescriptor DESCRIPTOR =
            new AgentDescriptor("demo", "示例", "测试用", List.of(), 1);

    /** 只关心 doInvoke 的实现，其余交给基类 */
    private static final class DemoAgent extends AbstractAgent {

        private final RuntimeException failure;

        private DemoAgent(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public AgentDescriptor descriptor() {
            return DESCRIPTOR;
        }

        @Override
        protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
            if (failure != null) {
                throw failure;
            }
            steps.add(AgentStep.ok("执行", "处理 " + request.text(), 1));
            return new AgentResult("好的", java.util.Map.of("len", request.text().length()),
                    List.copyOf(steps), null);
        }
    }

    private static AgentContext ctx() {
        return AgentContext.of("req-1", "trace-1", null, null);
    }

    @Test
    @DisplayName("成功：OK + 子类步骤 + requestId 透传")
    void success() {
        AgentResponse response = new DemoAgent(null).invoke(AgentRequest.of("你好"), ctx());

        assertThat(response.success()).isTrue();
        assertThat(response.status()).isEqualTo("OK");
        assertThat(response.requestId()).isEqualTo("req-1");
        assertThat(response.agentId()).isEqualTo("demo");
        assertThat(response.answer()).isEqualTo("好的");
        assertThat(response.data()).containsEntry("len", 2);
        assertThat(response.steps()).extracting(AgentStep::name).containsExactly("执行");
    }

    @Test
    @DisplayName("空输入：INVALID_INPUT，且不记失败步骤（还没开始执行）")
    void blankInputRejected() {
        AgentResponse response = new DemoAgent(null).invoke(AgentRequest.of("  "), ctx());

        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo(AgentErrorCode.INVALID_INPUT.code());
        assertThat(response.steps()).isEmpty();
    }

    @Test
    @DisplayName("下游异常：原样保留错误码，并补一条失败步骤")
    void upstreamErrorKeepsCode() {
        AgentResponse response = new DemoAgent(AgentException.upstream("模型超时", null))
                .invoke(AgentRequest.of("你好"), ctx());

        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo(AgentErrorCode.UPSTREAM_UNAVAILABLE.code());
        assertThat(response.errorMessage()).isEqualTo("模型超时");
        assertThat(response.steps()).extracting(AgentStep::success).containsExactly(false);
    }

    @Test
    @DisplayName("未预期异常：转 INTERNAL，不把堆栈细节暴露给调用方")
    void unexpectedErrorIsMasked() {
        AgentResponse response = new DemoAgent(new IllegalStateException("db down"))
                .invoke(AgentRequest.of("你好"), ctx());

        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo(AgentErrorCode.INTERNAL.code());
        assertThat(response.answer()).isEqualTo("处理失败，请稍后重试");
        assertThat(response.answer()).doesNotContain("db down");
    }

    @Test
    @DisplayName("context 为空也能跑：自建临时 requestId，不 NPE")
    void nullContextTolerated() {
        AgentResponse response = new DemoAgent(null).invoke(AgentRequest.of("你好"), null);

        assertThat(response.success()).isTrue();
        assertThat(response.requestId()).isEqualTo("adhoc");
    }
}
