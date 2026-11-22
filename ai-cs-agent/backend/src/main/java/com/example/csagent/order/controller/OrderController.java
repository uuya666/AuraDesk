package com.example.csagent.order.controller;

import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.order.dto.OrderLogisticsRequest;
import com.example.csagent.order.dto.OrderStatusRequest;
import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.service.OrderService;
import com.example.csagent.order.vo.OrderStatsVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 订单接口：对话页的订单卡走 GET /api/orders，后台管理页走 /page、/stats 与状态、物流接口。
 *
 * <p>分页另开路径而不改造老接口，避免破坏前端与 AI 工具依赖的返回结构。
 */
@Tag(name = "04. 订单", description = "订单列表、分页、统计、详情（含明细）、状态流转与物流维护")
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @Operation(summary = "按客户查询订单", description = "按创建时间倒序，返回数组（对话页订单卡使用）")
    @GetMapping
    public R<List<OrderInfo>> list(@RequestParam("customerId") Long customerId) {
        return R.ok(orderService.listByCustomer(customerId));
    }

    @Operation(summary = "订单分页列表", description = "支持客户、状态、关键词（订单号/商品名）筛选，附带件数合计")
    @GetMapping("/page")
    public R<PageResult<OrderInfo>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "customerId", required = false) Long customerId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "keyword", required = false) String keyword) {
        return R.ok(orderService.page(pageNum, pageSize, customerId, status, keyword));
    }

    @Operation(summary = "订单统计", description = "总数与各状态数量，供订单页顶部统计卡使用")
    @GetMapping("/stats")
    public R<OrderStatsVO> stats() {
        return R.ok(orderService.stats());
    }

    @Operation(summary = "按订单号查询订单详情", description = "含商品明细 items[] 与件数合计，订单不存在返回 404")
    @GetMapping("/{orderNo}")
    public R<OrderInfo> detail(@PathVariable("orderNo") String orderNo) {
        return R.ok(orderService.detailByOrderNo(orderNo));
    }

    @Operation(summary = "订单状态流转",
            description = "PAID→SHIPPED→DELIVERED→COMPLETED，任意状态可转 REFUNDING；发货前必须有运单号；非法流转返回 409")
    @PutMapping("/{orderNo}/status")
    public R<OrderInfo> updateStatus(@PathVariable("orderNo") String orderNo,
                                     @Valid @RequestBody OrderStatusRequest request) {
        return R.ok(orderService.updateStatus(orderNo, request.status()));
    }

    @Operation(summary = "修改物流信息", description = "只更新传入的字段；已完成的订单不允许修改")
    @PutMapping("/{orderNo}/logistics")
    public R<OrderInfo> updateLogistics(@PathVariable("orderNo") String orderNo,
                                        @Valid @RequestBody OrderLogisticsRequest request) {
        return R.ok(orderService.updateLogistics(orderNo, request));
    }
}
