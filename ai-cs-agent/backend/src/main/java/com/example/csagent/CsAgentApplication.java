package com.example.csagent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.SpringApplication;

@SpringBootApplication
@MapperScan({
        "com.example.csagent.product.mapper",
        "com.example.csagent.order.mapper",
        "com.example.csagent.ticket.mapper",
        "com.example.csagent.knowledge.mapper",
        "com.example.csagent.chat.mapper",
        "com.example.csagent.customer.mapper",
        "com.example.csagent.report.mapper",
        "com.example.csagent.prompt.mapper",
        "com.example.csagent.staff.mapper",
        "com.example.csagent.ai.mapper",
        "com.example.csagent.feedback.mapper",
        "com.example.csagent.oplog.mapper",
        "com.example.csagent.loginlog.mapper"
})
public class CsAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(CsAgentApplication.class, args);
    }
}
