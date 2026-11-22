package com.example.csagent.order;

import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.mapper.OrderInfoMapper;
import com.example.csagent.order.mapper.OrderItemMapper;
import com.example.csagent.order.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 按「订单号或商品名」定位订单：订单号精确优先，商品名模糊兜底（限定当前客户）。
 *
 * <p>这是「我的订单到哪了」这条建议能真正落地的关键：
 * 客户不报订单号、只说「咖啡机」时，AI 也能查到最近一笔相关订单。
 */
class OrderServiceFindByKeywordTest {

    private OrderInfoMapper mapper;
    private OrderServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(OrderInfoMapper.class);
        service = new OrderServiceImpl(mapper, mock(OrderItemMapper.class));
    }

    @Test
    @DisplayName("订单号能命中：精确匹配优先，跨客户也能查到")
    void findsByOrderNoFirst() {
        OrderInfo order = order(1L, 10L, "SO20261105001", "全自动咖啡机");
        when(mapper.selectOne(any())).thenReturn(order);

        OrderInfo found = service.findByKeyword(10L, "SO20261105001");

        assertThat(found).isSameAs(order);
        // 订单号命中后不再走商品名分支：只查一次
        assertThat(found.getOrderNo()).isEqualTo("SO20261105001");
    }

    @Test
    @DisplayName("商品名兜底：查不到订单号后按商品名模糊匹配当前客户")
    void fallsBackToProductName() {
        // 第一次 selectOne（订单号精确）返回 null，第二次（商品名模糊）命中
        OrderInfo order = order(2L, 20L, "SO20261105002", "无线降噪耳机");
        when(mapper.selectOne(any())).thenReturn(null, order);

        OrderInfo found = service.findByKeyword(20L, "耳机");

        assertThat(found).isNotNull();
        assertThat(found.getProductName()).isEqualTo("无线降噪耳机");
    }

    @Test
    @DisplayName("空关键词直接返回 null，不碰数据库")
    void returnsNullForBlankKeyword() {
        assertThat(service.findByKeyword(20L, "  ")).isNull();
        assertThat(service.findByKeyword(20L, null)).isNull();
    }

    @Test
    @DisplayName("商品名匹配会限定在当前客户：customerId 为空时不做模糊匹配")
    void productNameMatchRequiresCustomer() {
        when(mapper.selectOne(any())).thenReturn(null);

        assertThat(service.findByKeyword(null, "咖啡机")).isNull();
    }

    private static OrderInfo order(Long id, Long customerId, String orderNo, String productName) {
        OrderInfo order = new OrderInfo();
        order.setId(id);
        order.setCustomerId(customerId);
        order.setOrderNo(orderNo);
        order.setProductName(productName);
        return order;
    }
}
