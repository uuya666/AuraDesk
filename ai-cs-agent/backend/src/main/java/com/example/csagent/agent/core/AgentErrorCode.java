package com.example.csagent.agent.core;

/**
 * 智能体错误码。与 HTTP 状态码对齐，前端不用自己映射。
 *
 * <p>注意：{@code NOT_SUPPORTED} 用 422 而不是 404——路由找不到能处理的 Agent
 * 属于「请求本身没问题，但没人能接」，不是资源不存在。
 */
public enum AgentErrorCode {

    INVALID_INPUT(400, "AGENT_INVALID_INPUT", "输入不合法"),
    NOT_SUPPORTED(422, "AGENT_NOT_SUPPORTED", "没有能处理该请求的智能体"),
    TIMEOUT(504, "AGENT_TIMEOUT", "智能体执行超时"),
    UPSTREAM_UNAVAILABLE(503, "AGENT_UPSTREAM_UNAVAILABLE", "依赖的下游服务不可用"),
    INTERNAL(500, "AGENT_INTERNAL", "智能体内部异常");

    private final int httpStatus;
    private final String code;
    private final String message;

    AgentErrorCode(int httpStatus, String code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }

    public String message() {
        return message;
    }
}
