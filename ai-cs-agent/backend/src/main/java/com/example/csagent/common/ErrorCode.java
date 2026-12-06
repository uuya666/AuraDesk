package com.example.csagent.common;

/**
 * 业务错误码。HTTP 状态码与 code 保持一致，方便前端统一处理。
 */
public enum ErrorCode {

    BAD_REQUEST(400, "请求参数有误"),
    UNAUTHORIZED(401, "请先登录"),
    FORBIDDEN(403, "没有操作权限"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "当前状态不允许该操作"),
    /** 登录口令连续失败进入冷静期等限流场景 */
    TOO_MANY_REQUESTS(429, "请求过于频繁，请稍后再试"),
    INTERNAL_ERROR(500, "服务内部异常"),
    AI_UNAVAILABLE(503, "AI 服务暂不可用，请稍后重试");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
