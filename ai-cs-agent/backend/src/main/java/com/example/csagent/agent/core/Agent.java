package com.example.csagent.agent.core;

/**
 * 智能体扩展点：新增一个能力，只需要实现它并加 {@code @Component}。
 *
 * <p>约定（新实现照这个来，框架才能真正通用）：
 * <ol>
 *   <li>{@link #descriptor()} 的 id 全局唯一，路由规则靠它指过来；</li>
 *   <li>{@link #invoke} 不要向外抛异常——继承 {@link AbstractAgent} 就自动兜住了；</li>
 *   <li>耗时超过 1 秒的下游调用，自己设超时并降级，别让整条链路一起卡住；</li>
 *   <li>同 id 注册两次会在启动时直接失败（见 {@link AgentRegistry}），不做静默覆盖。</li>
 * </ol>
 *
 * <p>{@link #initialize} 用于预热（加载词表、建索引）。默认空实现：
 * 大多数 Agent 是「无状态 + 每次现查」，不该在启动时做重活。
 */
public interface Agent {

    AgentDescriptor descriptor();

    /** 初始化，允许重复调用（幂等）。容器启动后由注册表调用一次。 */
    default void initialize(AgentContext context) {
    }

    /** 是否愿意处理这个请求。默认都愿意；路由规则没命中时才用它做兜底筛选。 */
    default boolean supports(AgentRequest request) {
        return true;
    }

    AgentResponse invoke(AgentRequest request, AgentContext context);

    /** 健康状态，默认「能用」。依赖外部服务的 Agent 应覆写，暴露真实状态。 */
    default AgentHealth health() {
        return AgentHealth.up(descriptor().id());
    }
}
