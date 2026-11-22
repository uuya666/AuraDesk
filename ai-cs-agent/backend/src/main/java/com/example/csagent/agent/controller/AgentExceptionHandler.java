package com.example.csagent.agent.controller;

import com.example.csagent.agent.core.AgentException;
import com.example.csagent.common.R;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 智能体异常的 HTTP 映射。
 *
 * <p>正常情况下 {@code AbstractAgent} 已经把异常转成 FAILED 出参，走不到这里；
 * 这个处理器兜的是「框架外」抛出的异常（如新增规则时目标不存在）。
 * 用 {@code HIGHEST_PRECEDENCE} 是为了抢在全局兜底之前命中更具体的异常类型。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AgentExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AgentExceptionHandler.class);

    @ExceptionHandler(AgentException.class)
    public ResponseEntity<R<Void>> handle(AgentException e) {
        log.warn("智能体请求失败: {} {} agent={}", e.errorCode().code(), e.getMessage(), e.agentId());
        return ResponseEntity.status(e.errorCode().httpStatus())
                .body(R.fail(e.errorCode().httpStatus(), e.getMessage()));
    }
}
