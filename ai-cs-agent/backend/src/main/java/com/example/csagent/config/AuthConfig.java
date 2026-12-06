package com.example.csagent.config;

import com.example.csagent.auth.support.LoginInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 登录拦截配置：/api/** 全部要求登录，只放行注册与登录三件套。
 *
 * <p>放行 /me 是为了「未登录」也能拿到一个规范的 401 响应体，
 * 而不是被拦截器写成通用提示 —— 前端据此区分「要登录」和「登录人已失效」。
 */
@Configuration
public class AuthConfig implements WebMvcConfigurer {

    private final LoginInterceptor loginInterceptor;

    public AuthConfig(LoginInterceptor loginInterceptor) {
        this.loginInterceptor = loginInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(loginInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/register",
                        "/api/auth/login",
                        "/api/auth/captcha",
                        "/api/auth/sms/send",
                        "/api/auth/logout",
                        "/api/auth/me");
    }
}
