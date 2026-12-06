package com.example.csagent.oplog.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志埋点：贴在 Controller 的写操作方法上，由 {@link OpLogAspect} 统一记录。
 *
 * <p>为什么放在 Controller 而不是 Service：这一层能同时拿到「HTTP 语义」（路径、方法、
 * IP、UA）和「业务语义」（模块、动作），Service 内部被工具方法复用的写操作也能一次覆盖。
 *
 * <p>用法：
 * <pre>
 * &#64;OpLog(module = "TICKET", action = "ASSIGN")
 * public R&lt;Ticket&gt; assign(...)
 * </pre>
 * module / action 必须是 {@code Dicts.OP_LOG_MODULE} / {@code Dicts.OP_LOG_ACTION} 里的编码，
 * 前端通过 /api/dicts 翻成中文，写错只会显示原始编码，不会影响记录。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OpLog {

    /** 模块编码，见 Dicts.OP_LOG_MODULE */
    String module();

    /** 动作编码，见 Dicts.OP_LOG_ACTION */
    String action();

    /**
     * 是否记录请求参数摘要（默认记录）。
     * 入参含密码、验证码等敏感字段的接口请置 false，detail 会留空。
     */
    boolean args() default true;
}
