package com.example.csagent.customer.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.customer.dto.CustomerSaveRequest;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.vo.CustomerLookupVO;
import com.example.csagent.customer.vo.CustomerStatsVO;
import com.example.csagent.customer.vo.CustomerVO;

import java.util.List;

/**
 * 用户（客户）服务：客户切换器 / AI 工具用的轻量查询，以及用户管理页的增删改查。
 *
 * <p>{@link #list()} 与 {@link #require(Long)} 是对话、工单、订单共用的入口，语义不要改。
 * 有订单 / 会话 / 工单的用户只能停用不能删除。
 */
public interface CustomerService {

    /** 全部用户（含停用），前端切换器和各业务下拉用它 */
    List<Customer> list();

    /** 取用户实体，不存在抛 404 */
    Customer require(Long id);

    /** 用户管理页分页；level / enabled 为 null 表示不筛，keyword 同时匹配姓名与手机号 */
    PageResult<CustomerVO> page(int pageNum, int pageSize, String level, Integer enabled, String keyword);

    /**
     * 顶栏搜索用：按用户 ID、手机号或订单号定位到唯一用户。
     * 纯数字先当 ID，再当手机号；其余按订单号查。找不到抛 404。
     */
    CustomerLookupVO lookup(String keyword);

    CustomerVO detail(Long id);

    CustomerVO create(CustomerSaveRequest request);

    CustomerVO update(Long id, CustomerSaveRequest request);

    /** 启用 / 停用；停用只是档案标记，历史数据不受影响 */
    CustomerVO updateStatus(Long id, Integer enabled);

    void delete(Long id);

    CustomerStatsVO stats();
}
