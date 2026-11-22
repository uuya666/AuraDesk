package com.example.csagent.agent.core;

/**
 * 智能体异常。
 *
 * <p>只在 Agent 内部抛：{@link AbstractAgent} 会统一接住并转成 {@link AgentResponse}
 * 的 FAILED 结果，所以正常调用链路不会看到 5xx。
 * 留这个异常类型是为了让「输入错」和「下游挂了」在日志与出参里能区分开。
 */
public class AgentException extends RuntimeException {

    private final AgentErrorCode errorCode;
    private final String agentId;

    public AgentException(AgentErrorCode errorCode, String message) {
        this(errorCode, message, null, null);
    }

    public AgentException(AgentErrorCode errorCode, String message, String agentId) {
        this(errorCode, message, agentId, null);
    }

    public AgentException(AgentErrorCode errorCode, String message, Throwable cause) {
        this(errorCode, message, null, cause);
    }

    public AgentException(AgentErrorCode errorCode, String message, String agentId, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.agentId = agentId;
    }

    public static AgentException invalidInput(String message) {
        return new AgentException(AgentErrorCode.INVALID_INPUT, message);
    }

    public static AgentException unsupported(String message) {
        return new AgentException(AgentErrorCode.NOT_SUPPORTED, message);
    }

    public static AgentException upstream(String message, Throwable cause) {
        return new AgentException(AgentErrorCode.UPSTREAM_UNAVAILABLE, message, cause);
    }

    public AgentErrorCode errorCode() {
        return errorCode;
    }

    public String agentId() {
        return agentId;
    }
}
