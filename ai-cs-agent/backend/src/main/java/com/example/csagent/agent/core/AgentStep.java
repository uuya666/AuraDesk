package com.example.csagent.agent.core;

/**
 * 执行步骤：一条一行，用来回答「它刚才到底做了什么」。
 *
 * <p>路由决策、检索、降级都记一笔。出问题时不用翻日志，
 * 看 {@link AgentResponse#steps()} 就知道断在第几步。
 *
 * @param name    步骤名：路由 / 检索 / 调用下游 / 生成回答
 * @param detail  人话说明，允许为空
 * @param costMs  耗时
 * @param success 这一步是否成功（失败不代表整体失败，可能后面降级成功了）
 */
public record AgentStep(String name, String detail, long costMs, boolean success) {

    public static AgentStep ok(String name, String detail, long costMs) {
        return new AgentStep(name, detail, costMs, true);
    }

    public static AgentStep fail(String name, String detail, long costMs) {
        return new AgentStep(name, detail, costMs, false);
    }
}
