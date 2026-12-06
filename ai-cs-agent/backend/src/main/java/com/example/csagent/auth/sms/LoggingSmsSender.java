package com.example.csagent.auth.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 开发用短信通道：不调真实短信网关，把验证码打到日志。
 *
 * <p>生产请把 {@code app.auth.sms.provider} 换成真实实现（如阿里云），
 * 并关掉 {@code expose-code}，避免响应体泄露验证码。
 */
@Component
@ConditionalOnProperty(name = "app.auth.sms.provider", havingValue = "log", matchIfMissing = true)
public class LoggingSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

    @Override
    public void send(String phone, String code, SmsScene scene) {
        log.info("[SMS-MOCK] scene={} phone={} code={} （开发模式：未真正发短信）", scene, phone, code);
    }
}
