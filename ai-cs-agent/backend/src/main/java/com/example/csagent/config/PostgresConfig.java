package com.example.csagent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * PostgreSQL 侧的数据访问入口。
 *
 * <p>容器里 {@code @Primary} 的 DataSource 是 dynamic-datasource 的路由数据源，默认走 mysql；
 * 知识库需要一条固定的 PG 连接，所以从路由里把 pg 这根取出来单独包一个 JdbcTemplate。
 * 它不受 {@code @DS} 线程变量的影响——半夜重建索引时，不会因为当前线程停在 mysql 上而写错库。
 *
 * <p>注意这里<b>不</b>单独暴露一个 DataSource 类型的 bean：容器里再出现一个 DataSource
 * 会让 Spring Boot 的 SQL 初始化器和路由数据源互相等待，启动直接报循环依赖。
 */
@Configuration
public class PostgresConfig {

    public static final String PG_DATASOURCE = "pg";

    @Bean("pgJdbcTemplate")
    public JdbcTemplate pgJdbcTemplate(DataSource dataSource) {
        // 单数据源（切片测试）时 named() 原样返回，复用主库，别让容器缺 bean
        JdbcTemplate template = new JdbcTemplate(DataSourceRoutes.named(dataSource, PG_DATASOURCE));
        template.setQueryTimeout(30);
        return template;
    }
}
