package com.example.csagent.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.chat.entity.Conversation;
import com.example.csagent.chat.mapper.ConversationMapper;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.common.security.PasswordHash;
import com.example.csagent.customer.dto.CustomerSaveRequest;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import com.example.csagent.customer.mapper.CustomerOrderStat;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.customer.vo.CustomerLookupVO;
import com.example.csagent.customer.vo.CustomerStatsVO;
import com.example.csagent.customer.vo.CustomerVO;
import com.example.csagent.order.entity.OrderInfo;
import com.example.csagent.order.mapper.OrderInfoMapper;
import com.example.csagent.ticket.entity.Ticket;
import com.example.csagent.ticket.mapper.TicketMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 用户服务实现：手机号唯一、订单聚合、有业务数据时禁止删除。 */
@Service
public class CustomerServiceImpl implements CustomerService {

    private static final String LEVEL_VIP = "VIP";
    private static final String LEVEL_NORMAL = "NORMAL";
    private static final int ENABLED = 1;
    private static final int DISABLED = 0;
    /** lookup 的命中来源，前端按这个提示「从哪找到的」 */
    private static final String MATCH_ID = "ID";
    private static final String MATCH_PHONE = "PHONE";
    private static final String MATCH_ORDER_NO = "ORDER_NO";
    /** 纯数字才可能是 ID / 手机号；18 位以内不会把 Long.parseLong 撑爆 */
    private static final String DIGITS = "\\d{1,18}";
    /** 新建用户的初始口令，登录后由本人改（演示项目不做改密页） */
    private static final String DEFAULT_PASSWORD = "123456";

    private final CustomerMapper customerMapper;
    private final OrderInfoMapper orderInfoMapper;
    private final ConversationMapper conversationMapper;
    private final TicketMapper ticketMapper;

    public CustomerServiceImpl(CustomerMapper customerMapper,
                               OrderInfoMapper orderInfoMapper,
                               ConversationMapper conversationMapper,
                               TicketMapper ticketMapper) {
        this.customerMapper = customerMapper;
        this.orderInfoMapper = orderInfoMapper;
        this.conversationMapper = conversationMapper;
        this.ticketMapper = ticketMapper;
    }

    @Override
    public List<Customer> list() {
        return customerMapper.selectList(Wrappers.lambdaQuery(Customer.class)
                .orderByAsc(Customer::getId));
    }

    /** 取不到就抛 404，调用方不用再判空 */
    @Override
    public Customer require(Long id) {
        Customer customer = id == null ? null : customerMapper.selectById(id);
        if (customer == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在: " + id);
        }
        return customer;
    }

    @Override
    public PageResult<CustomerVO> page(int pageNum, int pageSize, String level, Integer enabled, String keyword) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        checkLevelIfPresent(level);
        checkEnabledIfPresent(enabled);

        LambdaQueryWrapper<Customer> wrapper = Wrappers.lambdaQuery(Customer.class)
                .eq(StringUtils.hasText(level), Customer::getLevel, level)
                .eq(enabled != null, Customer::getEnabled, enabled)
                .orderByDesc(Customer::getCreatedAt)
                .orderByDesc(Customer::getId);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Customer::getName, kw)
                    .or().like(Customer::getPhone, kw)
                    .or().like(Customer::getAccount, kw));
        }

        IPage<Customer> result = customerMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        Map<Long, CustomerOrderStat> orderStats = orderStatsMap();
        List<CustomerVO> list = result.getRecords().stream()
                .map(customer -> toVO(customer, orderStats.get(customer.getId())))
                .toList();
        return PageResult.of(list, result.getTotal(), safePageNum, safePageSize);
    }

    @Override
    public CustomerLookupVO lookup(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        if (!StringUtils.hasText(kw)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请输入用户 ID、手机号或订单号");
        }

        // 纯数字：先当用户 ID（客服手边最常见的是 id），查不到再当手机号
        if (kw.matches(DIGITS)) {
            Customer byId = customerMapper.selectById(Long.parseLong(kw));
            if (byId != null) {
                return lookupResult(byId, MATCH_ID, null);
            }
            Customer byPhone = customerMapper.selectOne(Wrappers.lambdaQuery(Customer.class)
                    .eq(Customer::getPhone, kw)
                    .last("limit 1"));
            if (byPhone != null) {
                return lookupResult(byPhone, MATCH_PHONE, null);
            }
        }

        // 订单号带字母前缀（SO2026...），顺带兜住纯数字的订单号
        OrderInfo order = orderInfoMapper.selectOne(Wrappers.lambdaQuery(OrderInfo.class)
                .eq(OrderInfo::getOrderNo, kw)
                .last("limit 1"));
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "没有找到与「" + kw + "」对应的用户，请核对订单号或用户 ID");
        }
        Customer owner = customerMapper.selectById(order.getCustomerId());
        if (owner == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单 " + order.getOrderNo() + " 对应的用户已不存在");
        }
        return lookupResult(owner, MATCH_ORDER_NO, order.getOrderNo());
    }

    private CustomerLookupVO lookupResult(Customer customer, String matchType, String orderNo) {
        return new CustomerLookupVO(toVO(customer, orderStatsMap().get(customer.getId())), matchType, orderNo);
    }

    @Override
    public CustomerVO detail(Long id) {
        Customer customer = require(id);
        return toVO(customer, orderStatsMap().get(id));
    }

    @Override
    public CustomerVO create(CustomerSaveRequest request) {
        checkPhone(request.phone(), null);
        checkAccount(request.account(), null);

        Customer customer = new Customer();
        customer.setName(request.name().trim());
        customer.setPhone(request.phone().trim());
        customer.setAccount(normalizeAccount(request.account()));
        customer.setLevel(normalizeLevel(request.level()));
        customer.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
        customer.setEnabled(normalizeEnabled(request.enabled()));
        // 新建用户默认口令，登录后由本人改（演示项目不做改密页）
        customer.setPassword(PasswordHash.encode(DEFAULT_PASSWORD));
        customerMapper.insert(customer);
        return detail(customer.getId());
    }

    @Override
    public CustomerVO update(Long id, CustomerSaveRequest request) {
        require(id);
        checkPhone(request.phone(), id);
        checkAccount(request.account(), id);

        String remark = request.remark() == null ? "" : request.remark().trim();
        // account 允许清空（传空串 = 以后只能用手机号登录），而 updateById 会跳过 null 字段，
        // 所以这里用 UpdateWrapper 显式 set，才能把已有的账号真正置成 NULL
        LambdaUpdateWrapper<Customer> wrapper = Wrappers.lambdaUpdate(Customer.class)
                .eq(Customer::getId, id)
                .set(Customer::getName, request.name().trim())
                .set(Customer::getPhone, request.phone().trim())
                .set(Customer::getAccount, normalizeAccount(request.account()))
                .set(Customer::getLevel, normalizeLevel(request.level()))
                .set(Customer::getRemark, remark)
                .set(Customer::getEnabled, normalizeEnabled(request.enabled()));
        customerMapper.update(null, wrapper);
        return detail(id);
    }

    @Override
    public CustomerVO updateStatus(Long id, Integer enabled) {
        require(id);
        Customer patch = new Customer();
        patch.setId(id);
        patch.setEnabled(normalizeEnabled(enabled));
        customerMapper.updateById(patch);
        return detail(id);
    }

    @Override
    public void delete(Long id) {
        require(id);
        long orders = countOrders(id);
        long conversations = countConversations(id);
        long tickets = countTickets(id);
        if (orders + conversations + tickets > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "该用户还有 " + orders + " 笔订单、" + conversations + " 个会话、" + tickets
                            + " 个工单，不能删除，请改为停用");
        }
        customerMapper.deleteById(id);
    }

    @Override
    public CustomerStatsVO stats() {
        long total = count(Wrappers.lambdaQuery(Customer.class));
        long vip = count(Wrappers.lambdaQuery(Customer.class).eq(Customer::getLevel, LEVEL_VIP));
        long normal = count(Wrappers.lambdaQuery(Customer.class).eq(Customer::getLevel, LEVEL_NORMAL));
        long disabled = count(Wrappers.lambdaQuery(Customer.class).eq(Customer::getEnabled, DISABLED));
        return new CustomerStatsVO(total, vip, normal, disabled);
    }

    private long count(LambdaQueryWrapper<Customer> wrapper) {
        Long value = customerMapper.selectCount(wrapper);
        return value == null ? 0 : value;
    }

    private long countOrders(Long customerId) {
        Long value = orderInfoMapper.selectCount(
                Wrappers.lambdaQuery(OrderInfo.class).eq(OrderInfo::getCustomerId, customerId));
        return value == null ? 0 : value;
    }

    private long countConversations(Long customerId) {
        Long value = conversationMapper.selectCount(
                Wrappers.lambdaQuery(Conversation.class).eq(Conversation::getCustomerId, customerId));
        return value == null ? 0 : value;
    }

    private long countTickets(Long customerId) {
        Long value = ticketMapper.selectCount(
                Wrappers.lambdaQuery(Ticket.class).eq(Ticket::getCustomerId, customerId));
        return value == null ? 0 : value;
    }

    /** customerId → 订单聚合；用户量小，一次全查比按 id 逐个查省事 */
    private Map<Long, CustomerOrderStat> orderStatsMap() {
        return customerMapper.selectOrderStats().stream()
                .collect(Collectors.toMap(CustomerOrderStat::getCustomerId, Function.identity(), (a, b) -> a));
    }

    /** 手机号全表唯一：改自己时要把自己排除掉 */
    private void checkPhone(String phone, Long selfId) {
        String value = phone.trim();
        LambdaQueryWrapper<Customer> wrapper = Wrappers.lambdaQuery(Customer.class)
                .eq(Customer::getPhone, value)
                .ne(selfId != null, Customer::getId, selfId);
        Customer exists = customerMapper.selectOne(wrapper.last("limit 1"));
        if (exists != null) {
            throw new BizException(ErrorCode.CONFLICT, "手机号 " + value + " 已被「" + exists.getName() + "」使用");
        }
    }

    private void checkAccount(String account, Long selfId) {
        if (!StringUtils.hasText(account)) {
            return;
        }
        String value = account.trim();
        LambdaQueryWrapper<Customer> wrapper = Wrappers.lambdaQuery(Customer.class)
                .eq(Customer::getAccount, value)
                .ne(selfId != null, Customer::getId, selfId);
        Customer exists = customerMapper.selectOne(wrapper.last("limit 1"));
        if (exists != null) {
            throw new BizException(ErrorCode.CONFLICT, "账号 " + value + " 已被「" + exists.getName() + "」使用");
        }
    }

    /** 账号留空统一存 NULL：唯一索引允许多个 NULL，但多个空串会互相冲突 */
    private String normalizeAccount(String account) {
        return StringUtils.hasText(account) ? account.trim() : null;
    }

    private void checkLevelIfPresent(String level) {
        if (StringUtils.hasText(level) && !Dicts.contains(Dicts.CUSTOMER_LEVEL, level)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的用户等级: " + level);
        }
    }

    private void checkEnabledIfPresent(Integer enabled) {
        if (enabled != null && enabled != ENABLED && enabled != DISABLED) {
            throw new BizException(ErrorCode.BAD_REQUEST, "enabled 只能是 0 或 1");
        }
    }

    private String normalizeLevel(String level) {
        if (!StringUtils.hasText(level)) {
            return LEVEL_NORMAL;
        }
        String value = level.trim().toUpperCase();
        if (!Dicts.contains(Dicts.CUSTOMER_LEVEL, value)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的用户等级: " + level);
        }
        return value;
    }

    private int normalizeEnabled(Integer enabled) {
        if (enabled == null) {
            return ENABLED;
        }
        if (enabled != ENABLED && enabled != DISABLED) {
            throw new BizException(ErrorCode.BAD_REQUEST, "enabled 只能是 0 或 1");
        }
        return enabled;
    }

    private CustomerVO toVO(Customer customer, CustomerOrderStat stat) {
        long orderCount = stat == null || stat.getOrderCount() == null ? 0 : stat.getOrderCount();
        BigDecimal totalAmount = stat == null || stat.getTotalAmount() == null ? BigDecimal.ZERO : stat.getTotalAmount();
        return new CustomerVO(
                customer.getId(),
                customer.getName(),
                customer.getPhone(),
                customer.getAccount(),
                customer.getAvatar(),
                customer.getLevel(),
                customer.getRemark(),
                customer.getEnabled(),
                orderCount,
                totalAmount,
                customer.getCreatedAt());
    }
}
