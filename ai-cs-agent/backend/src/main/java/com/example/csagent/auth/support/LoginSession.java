package com.example.csagent.auth.support;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

/**
 * 登录态读写：登录人 ID 存在 HttpSession 里，cookie 是 JSESSIONID。
 *
 * <p>演示项目用容器会话即可（单实例、重启即失效）；多实例部署时应换成
 * Spring Session + Redis，key 与下面的常量保持一致。
 */
@Component
public class LoginSession {

    public static final String KEY = "CS_LOGIN_CUSTOMER_ID";

    /** 取当前登录人 ID，没有登录态返回 null */
    public Long customerId(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(KEY);
        if (value instanceof Number number) {
            return number.longValue();
        }
        return value == null ? null : Long.valueOf(value.toString());
    }

    public void bind(HttpSession session, Long customerId) {
        session.setAttribute(KEY, customerId);
    }

    public void clear(HttpSession session) {
        if (session != null) {
            session.removeAttribute(KEY);
        }
    }
}
