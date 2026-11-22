package com.example.csagent.auth.support;

import com.example.csagent.common.R;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 登录拦截：/api/** 下除登录相关接口外，没有会话一律 401。
 *
 * <p>返回体和业务接口同构（{@link R}），前端 {@code Api.request} 只认 401 状态码，
 * 拿到就能统一弹登录层。预检请求直接放行，否则浏览器跨域探测会被挡。
 */
@Component
public class LoginInterceptor implements HandlerInterceptor {

    private final LoginSession loginSession;
    private final ObjectMapper objectMapper;

    public LoginInterceptor(LoginSession loginSession, ObjectMapper objectMapper) {
        this.loginSession = loginSession;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (loginSession.customerId(request.getSession(false)) != null) {
            return true;
        }

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(R.fail(401, "请先登录")));
        return false;
    }
}
