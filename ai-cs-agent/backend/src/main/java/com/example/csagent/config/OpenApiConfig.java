package com.example.csagent.config;

import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 在线接口文档配置。
 * 启动后访问 http://localhost:8080/swagger-ui.html ，可直接在页面上调试所有接口。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI csAgentOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("AuraDesk 智能客服工作台 API")
                        .version("1.0.0")
                        .description("""
                                Spring AI 入门案例接口文档。
                                除 POST /api/chat/stream 返回 SSE 流外，其余接口统一返回 {code, message, data, timestamp}。
                                code=200 表示成功；400 参数错误；401 未登录 / 凭证错误；403 账号停用；404 资源不存在；409 状态冲突；500 服务异常；503 AI 不可用。
                                除 /api/auth/login、/api/auth/logout、/api/auth/me 外，所有 /api/** 都需要先登录（JSESSIONID 会话）。
                                """)
                        .contact(new Contact().name("AuraDesk 学习项目")))
                .servers(List.of(new Server().url("http://localhost:8080").description("本地开发环境")));
    }
}
