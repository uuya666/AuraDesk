package com.example.csagent.common;

/**
 * 统一响应体。所有 JSON 接口都返回这个结构，SSE 流式接口除外。
 *
 * @param code      业务状态码，200 表示成功，其它见 {@link ErrorCode}
 * @param message   提示信息
 * @param data      业务数据，失败时为 null
 * @param timestamp 服务端时间戳（毫秒）
 */
public record R<T>(int code, String message, T data, long timestamp) {

    public static <T> R<T> ok(T data) {
        return new R<>(200, "success", data, System.currentTimeMillis());
    }

    public static R<Void> ok() {
        return new R<>(200, "success", null, System.currentTimeMillis());
    }

    public static <T> R<T> fail(int code, String message) {
        return new R<>(code, message, null, System.currentTimeMillis());
    }
}
