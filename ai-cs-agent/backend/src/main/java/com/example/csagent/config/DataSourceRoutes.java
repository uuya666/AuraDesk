package com.example.csagent.config;

import com.baomidou.dynamic.datasource.DynamicRoutingDataSource;

import javax.sql.DataSource;

/**
 * 从 dynamic-datasource 的路由数据源里取出某一个命名库。
 *
 * <p>为什么需要它：容器里 {@code @Primary} 的 DataSource 是路由数据源，
 * 拿它直接开连接会落到主库；PG 侧（向量库、记忆错配）必须显式指名道姓。
 * 单数据源环境（切片测试）下没有路由，原样返回，别让调用方缺 bean。
 */
public final class DataSourceRoutes {

    public static final String MYSQL = "mysql";
    public static final String PG = "pg";

    private DataSourceRoutes() {
    }

    public static DataSource named(DataSource dataSource, String name) {
        if (dataSource instanceof DynamicRoutingDataSource routing) {
            DataSource target = routing.getDataSource(name);
            if (target != null) {
                return target;
            }
        }
        return dataSource;
    }
}
