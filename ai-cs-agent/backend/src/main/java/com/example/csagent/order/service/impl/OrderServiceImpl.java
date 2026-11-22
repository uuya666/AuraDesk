package com.example.csagent.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.order.dto.OrderLogisticsRequest;
import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.entity.OrderItem;
import com.example.csagent.order.enums.OrderStatus;
import com.example.csagent.order.mapper.OrderInfoMapper;
import com.example.csagent.order.mapper.OrderItemMapper;
import com.example.csagent.order.service.OrderService;
import com.example.csagent.order.vo.OrderStatsVO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 订单服务实现：状态机流转 + 发货前运单号校验，明细按需填充。 */
@Service
public class OrderServiceImpl implements OrderService {

    private final OrderInfoMapper orderInfoMapper;
    private final OrderItemMapper orderItemMapper;

    public OrderServiceImpl(OrderInfoMapper orderInfoMapper,
                            OrderItemMapper orderItemMapper) {
        this.orderInfoMapper = orderInfoMapper;
        this.orderItemMapper = orderItemMapper;
    }

    @Override
    public List<OrderInfo> listByCustomer(Long customerId) {
        return orderInfoMapper.selectList(Wrappers.lambdaQuery(OrderInfo.class)
                .eq(OrderInfo::getCustomerId, customerId)
                .orderByDesc(OrderInfo::getCreatedAt));
    }

    /** 按订单号查，查不到返回 null（工具里需要「查不到」这种正常分支，所以不抛异常） */
    @Override
    public OrderInfo findByOrderNo(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return null;
        }
        return orderInfoMapper.selectOne(Wrappers.lambdaQuery(OrderInfo.class)
                .eq(OrderInfo::getOrderNo, orderNo.trim())
                .last("LIMIT 1"));
    }

    /** 按「订单号或商品名」查当前客户订单：订单号精确优先，商品名模糊兜底，最近一笔在前 */
    @Override
    public OrderInfo findByKeyword(Long customerId, String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        String kw = keyword.trim();

        // 1. 先当订单号精确查（跨客户也能命中，客户报订单号时最准）
        OrderInfo byNo = findByOrderNo(kw);
        if (byNo != null) {
            return byNo;
        }

        // 2. 按商品名模糊查，限定在「当前客户」名下，避免把别人的单说成客户的
        if (customerId == null) {
            return null;
        }
        return orderInfoMapper.selectOne(Wrappers.lambdaQuery(OrderInfo.class)
                .eq(OrderInfo::getCustomerId, customerId)
                .like(OrderInfo::getProductName, kw)
                .orderByDesc(OrderInfo::getCreatedAt)
                .orderByDesc(OrderInfo::getId)
                .last("LIMIT 1"));
    }

    /**
     * 后台分页列表。keyword 同时匹配订单号与商品名，方便客服按"客户说的那句话"直接搜。
     */
    @Override
    public PageResult<OrderInfo> page(int pageNum, int pageSize, Long customerId, String status, String keyword) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        if (StringUtils.hasText(status) && !Dicts.contains(Dicts.ORDER_STATUS, status)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的订单状态: " + status);
        }

        LambdaQueryWrapper<OrderInfo> wrapper = Wrappers.lambdaQuery(OrderInfo.class)
                .eq(customerId != null, OrderInfo::getCustomerId, customerId)
                .eq(StringUtils.hasText(status), OrderInfo::getStatus, status)
                .orderByDesc(OrderInfo::getCreatedAt)
                .orderByDesc(OrderInfo::getId);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(OrderInfo::getOrderNo, kw).or().like(OrderInfo::getProductName, kw));
        }

        IPage<OrderInfo> result = orderInfoMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<OrderInfo> records = result.getRecords();
        fillTotalQuantity(records);
        return PageResult.of(records, result.getTotal(), safePageNum, safePageSize);
    }

    /** 详情：在 findByOrderNo 基础上补明细，找不到抛 404 */
    @Override
    public OrderInfo detailByOrderNo(String orderNo) {
        OrderInfo order = requireByOrderNo(orderNo);
        fillItems(order);
        return order;
    }

    /**
     * 状态流转。规则见 {@link OrderStatus}。
     *
     * <p>两条联动：
     * <ul>
     *   <li>发货前必须有运单号，否则客户查不到物流；</li>
     *   <li>发货自动把物流置为「运输中」，签收自动置为「已签收」，省一次手工操作。</li>
     * </ul>
     */
    @Override
    public OrderInfo updateStatus(String orderNo, String status) {
        OrderInfo order = requireByOrderNo(orderNo);
        OrderStatus current = OrderStatus.of(order.getStatus());
        OrderStatus target = OrderStatus.of(status);
        current.checkTransitTo(target);

        if (target.requiresTrackingNo() && !StringUtils.hasText(order.getTrackingNo())) {
            throw new BizException(ErrorCode.CONFLICT, "发货前请先填写运单号");
        }

        OrderInfo patch = new OrderInfo();
        patch.setId(order.getId());
        patch.setStatus(target.name());
        if (target == OrderStatus.SHIPPED) {
            patch.setLogisticsStatus("IN_TRANSIT");
        } else if (target == OrderStatus.DELIVERED) {
            patch.setLogisticsStatus("DELIVERED");
        }
        orderInfoMapper.updateById(patch);
        return detailByOrderNo(orderNo);
    }

    /**
     * 物流信息维护（快递公司 / 运单号 / 物流状态 / 轨迹）。
     *
     * <p>只更新传了值的字段；已完成的订单不允许再改，避免历史订单被事后篡改。
     */
    @Override
    public OrderInfo updateLogistics(String orderNo, OrderLogisticsRequest request) {
        OrderInfo order = requireByOrderNo(orderNo);
        OrderStatus current = OrderStatus.of(order.getStatus());

        if (current.isCompleted()) {
            throw new BizException(ErrorCode.CONFLICT, "已完成的订单不能修改物流信息");
        }
        if (StringUtils.hasText(request.logisticsStatus())
                && !Dicts.contains(Dicts.LOGISTICS_STATUS, request.logisticsStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的物流状态: " + request.logisticsStatus());
        }
        // 已发货的订单如果把运单号清空，AI 的 trackLogistics 会退回"尚未发货"分支，客户会被误导
        if (current.locksTrackingNo()
                && StringUtils.hasText(order.getTrackingNo())
                && !StringUtils.hasText(request.trackingNo())) {
            throw new BizException(ErrorCode.CONFLICT, "订单已发货，运单号不能清空");
        }

        OrderInfo patch = new OrderInfo();
        patch.setId(order.getId());
        patch.setLogisticsCompany(trimToNull(request.logisticsCompany()));
        patch.setTrackingNo(trimToNull(request.trackingNo()));
        patch.setLogisticsStatus(trimToNull(request.logisticsStatus()));
        patch.setLogisticsInfo(trimToNull(request.logisticsInfo()));
        orderInfoMapper.updateById(patch);
        return detailByOrderNo(orderNo);
    }

    /** 订单页顶部统计卡 */
    @Override
    public OrderStatsVO stats() {
        long total = count(null);
        return new OrderStatsVO(
                total,
                count(OrderStatus.PAID.name()),
                count(OrderStatus.SHIPPED.name()),
                count(OrderStatus.DELIVERED.name()),
                count(OrderStatus.COMPLETED.name()),
                count(OrderStatus.REFUNDING.name()));
    }

    private long count(String status) {
        Long value = orderInfoMapper.selectCount(Wrappers.lambdaQuery(OrderInfo.class)
                .eq(StringUtils.hasText(status), OrderInfo::getStatus, status));
        return value == null ? 0L : value;
    }

    private OrderInfo requireByOrderNo(String orderNo) {
        OrderInfo order = findByOrderNo(orderNo);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在: " + orderNo);
        }
        return order;
    }

    private void fillItems(OrderInfo order) {
        List<OrderItem> items = orderItemMapper.selectList(Wrappers.lambdaQuery(OrderItem.class)
                .eq(OrderItem::getOrderId, order.getId())
                .orderByAsc(OrderItem::getId));
        order.setItems(items);
        order.setTotalQuantity(items.stream()
                .mapToInt(item -> item.getQuantity() == null ? 0 : item.getQuantity())
                .sum());
    }

    /**
     * 列表页补件数：整页只发一条 in 查询，再在内存里按订单聚合，避免 N+1。
     */
    private void fillTotalQuantity(List<OrderInfo> orders) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        List<Long> orderIds = orders.stream().map(OrderInfo::getId).toList();
        List<OrderItem> items = orderItemMapper.selectList(Wrappers.lambdaQuery(OrderItem.class)
                .in(OrderItem::getOrderId, orderIds));
        Map<Long, Integer> quantities = items.stream()
                .collect(Collectors.groupingBy(OrderItem::getOrderId,
                        Collectors.summingInt(item -> item.getQuantity() == null ? 0 : item.getQuantity())));
        orders.forEach(order -> order.setTotalQuantity(quantities.getOrDefault(order.getId(), 0)));
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
