package com.example.csagent.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.csagent.customer.entity.Customer;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface CustomerMapper extends BaseMapper<Customer> {

    /**
     * 一次捞出「每个用户有几笔订单、累计消费多少」。
     *
     * <p>用户列表要显示这两列，逐行去查订单就是 N+1；这里直接在库里聚合，
     * 服务层拿 Map 一贴就完事。没有订单的用户不会出现在结果里，取不到按 0 处理。
     */
    @Select("SELECT customer_id AS customerId, COUNT(*) AS orderCount, COALESCE(SUM(amount), 0) AS totalAmount "
            + "FROM orders GROUP BY customer_id")
    List<CustomerOrderStat> selectOrderStats();
}
