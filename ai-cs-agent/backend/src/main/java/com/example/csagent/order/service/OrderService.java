package com.example.csagent.order.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.order.dto.OrderLogisticsRequest;
import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.vo.OrderStatsVO;

import java.util.List;

/**
 * 订单服务：查询、分页、状态流转、物流维护。
 *
 * <p>{@link #listByCustomer} 与 {@link #findByOrderNo} 是 AI 工具的入口，
 * 查不到返回 null 的语义不要改（工具里「查不到」是正常分支，不是异常）。
 */
public interface OrderService {

    List<OrderInfo> listByCustomer(Long customerId);

    /** 按订单号查，查不到返回 null */
    OrderInfo findByOrderNo(String orderNo);

    /**
     * 按「订单号或商品名」查当前客户的订单：先按订单号精确匹配，查不到再按商品名模糊匹配。
     *
     * <p>客户常说「我买的咖啡机到哪了」而不是报订单号，AI 工具需要能按商品名定位。
     * 同一客户同名商品可能有多笔，按时间倒序取最近一笔。
     */
    OrderInfo findByKeyword(Long customerId, String keyword);

    PageResult<OrderInfo> page(int pageNum, int pageSize, Long customerId, String status, String keyword);

    /** 详情带明细与总件数；订单号不存在抛 404 */
    OrderInfo detailByOrderNo(String orderNo);

    /** 状态流转，非法流转抛 409；发货前必须已填运单号 */
    OrderInfo updateStatus(String orderNo, String status);

    OrderInfo updateLogistics(String orderNo, OrderLogisticsRequest request);

    OrderStatsVO stats();
}
