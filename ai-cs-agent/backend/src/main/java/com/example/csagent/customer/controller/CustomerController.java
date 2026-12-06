package com.example.csagent.customer.controller;

import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.customer.dto.CustomerSaveRequest;
import com.example.csagent.customer.dto.CustomerStatusRequest;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.customer.vo.CustomerLookupVO;
import com.example.csagent.customer.vo.CustomerStatsVO;
import com.example.csagent.customer.vo.CustomerVO;
import com.example.csagent.oplog.support.OpLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 用户（客户）管理：档案增删改查、启停用，以及顶部客户切换用的全量列表。 */
@Tag(name = "09. 用户", description = "用户分页/详情/增删改、启停用、订单聚合")
@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @Operation(summary = "用户全量列表", description = "前端左上角的客户切换器与各业务下拉使用，含停用用户")
    @GetMapping
    public R<List<Customer>> list() {
        return R.ok(customerService.list());
    }

    @Operation(summary = "用户分页列表", description = "支持等级、状态、关键词（姓名/手机号）筛选，按注册时间倒序")
    @GetMapping("/page")
    public R<PageResult<CustomerVO>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "level", required = false) String level,
            @RequestParam(name = "enabled", required = false) Integer enabled,
            @RequestParam(name = "keyword", required = false) String keyword) {
        return R.ok(customerService.page(pageNum, pageSize, level, enabled, keyword));
    }

    @Operation(summary = "用户统计", description = "总数 / VIP / 普通 / 停用")
    @GetMapping("/stats")
    public R<CustomerStatsVO> stats() {
        return R.ok(customerService.stats());
    }

    @Operation(summary = "按用户 ID / 手机号 / 订单号定位用户",
            description = "顶栏搜索切换当前用户用；纯数字先当 ID 再当手机号，其余按订单号查，找不到返回 404")
    @GetMapping("/lookup")
    public R<CustomerLookupVO> lookup(@RequestParam("keyword") String keyword) {
        return R.ok(customerService.lookup(keyword));
    }

    @Operation(summary = "用户详情", description = "带订单数与累计消费；不存在返回 404")
    @GetMapping("/{id}")
    public R<CustomerVO> detail(@PathVariable("id") Long id) {
        return R.ok(customerService.detail(id));
    }

    @Operation(summary = "新增用户", description = "手机号全表唯一，重复返回 409")
    @OpLog(module = "CUSTOMER", action = "CREATE")
    @PostMapping
    public R<CustomerVO> create(@Valid @RequestBody CustomerSaveRequest request) {
        return R.ok(customerService.create(request));
    }

    @Operation(summary = "修改用户", description = "手机号重复返回 409；备注传空串表示清空")
    @PutMapping("/{id}")
    @OpLog(module = "CUSTOMER", action = "UPDATE")
    public R<CustomerVO> update(@PathVariable("id") Long id,
                                @Valid @RequestBody CustomerSaveRequest request) {
        return R.ok(customerService.update(id, request));
    }

    @Operation(summary = "启用 / 停用", description = "停用只是档案标记，历史订单、会话、工单照常可查")
    @PutMapping("/{id}/status")
    @OpLog(module = "CUSTOMER", action = "STATUS")
    public R<CustomerVO> updateStatus(@PathVariable("id") Long id,
                                      @Valid @RequestBody CustomerStatusRequest request) {
        return R.ok(customerService.updateStatus(id, request.enabled()));
    }

    @Operation(summary = "删除用户", description = "还有订单/会话/工单时返回 409，请改为停用")
    @DeleteMapping("/{id}")
    @OpLog(module = "CUSTOMER", action = "DELETE")
    public R<Void> delete(@PathVariable("id") Long id) {
        customerService.delete(id);
        return R.ok();
    }
}
