package com.example.csagent.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.ticket.dto.TicketCreateRequest;
import com.example.csagent.ticket.entity.Ticket;
import com.example.csagent.ticket.enums.TicketStatus;
import com.example.csagent.ticket.mapper.TicketMapper;
import com.example.csagent.ticket.service.TicketService;
import com.example.csagent.ticket.vo.TicketStatsVO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/** 工单服务实现：工单号生成、状态机校验、指派即转处理中。 */
@Service
public class TicketServiceImpl implements TicketService {

    private static final DateTimeFormatter TICKET_NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final TicketMapper ticketMapper;
    private final CustomerService customerService;

    public TicketServiceImpl(TicketMapper ticketMapper,
                             CustomerService customerService) {
        this.ticketMapper = ticketMapper;
        this.customerService = customerService;
    }

    @Override
    public PageResult<Ticket> page(int pageNum, int pageSize, String status, String priority, String keyword) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        LambdaQueryWrapper<Ticket> wrapper = Wrappers.lambdaQuery(Ticket.class)
                .eq(StringUtils.hasText(status), Ticket::getStatus, status)
                .eq(StringUtils.hasText(priority), Ticket::getPriority, priority)
                .orderByDesc(Ticket::getCreatedAt);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Ticket::getTitle, kw)
                    .or().like(Ticket::getTicketNo, kw)
                    .or().like(Ticket::getCustomerName, kw));
        }

        IPage<Ticket> result = ticketMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), safePageNum, safePageSize);
    }

    @Override
    public Ticket require(Long id) {
        Ticket ticket = id == null ? null : ticketMapper.selectById(id);
        if (ticket == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "工单不存在: " + id);
        }
        return ticket;
    }

    /**
     * 创建工单。手工建单和 AI 建单都走这里，保证规则一致。
     * 分类/优先级非法时自动降级，不因为模型给了奇怪的值就失败。
     */
    @Override
    public Ticket create(TicketCreateRequest request) {
        Customer customer = customerService.require(request.customerId());

        Ticket ticket = new Ticket();
        ticket.setTicketNo(nextTicketNo());
        ticket.setConversationId(StringUtils.hasText(request.conversationId()) ? request.conversationId() : null);
        ticket.setCustomerId(customer.getId());
        ticket.setCustomerName(customer.getName());
        ticket.setTitle(request.title().trim());
        ticket.setContent(request.content().trim());
        ticket.setCategory(normalize(Dicts.TICKET_CATEGORY, request.category(), "OTHER"));
        ticket.setPriority(normalize(Dicts.TICKET_PRIORITY, request.priority(), "MEDIUM"));
        ticket.setStatus(TicketStatus.PENDING.name());
        ticket.setAssignee(StringUtils.hasText(request.assignee()) ? request.assignee() : null);
        ticketMapper.insert(ticket);
        return ticketMapper.selectById(ticket.getId());
    }

    /** 状态流转，规则见 {@link TicketStatus} */
    @Override
    public Ticket updateStatus(Long id, String status) {
        Ticket ticket = require(id);
        TicketStatus current = TicketStatus.of(ticket.getStatus());
        TicketStatus target = TicketStatus.of(status);
        current.checkTransitTo(target);

        Ticket update = new Ticket();
        update.setId(id);
        update.setStatus(target.name());
        if (target.isClosed()) {
            update.setClosedAt(LocalDateTime.now());
        }
        ticketMapper.updateById(update);
        return require(id);
    }

    @Override
    public Ticket assign(Long id, String assignee) {
        Ticket ticket = require(id);
        if (TicketStatus.CLOSED.name().equals(ticket.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "已关闭的工单不能指派");
        }
        Ticket update = new Ticket();
        update.setId(id);
        update.setAssignee(assignee.trim());
        // 指派后自动进入处理中，省去客服再点一次
        if (TicketStatus.PENDING.name().equals(ticket.getStatus())) {
            update.setStatus(TicketStatus.PROCESSING.name());
        }
        ticketMapper.updateById(update);
        return require(id);
    }

    @Override
    public TicketStatsVO stats() {
        long pending = count(Wrappers.lambdaQuery(Ticket.class).eq(Ticket::getStatus, TicketStatus.PENDING.name()));
        long processing = count(Wrappers.lambdaQuery(Ticket.class).eq(Ticket::getStatus, TicketStatus.PROCESSING.name()));
        long resolved = count(Wrappers.lambdaQuery(Ticket.class).eq(Ticket::getStatus, TicketStatus.RESOLVED.name()));
        long closed = count(Wrappers.lambdaQuery(Ticket.class).eq(Ticket::getStatus, TicketStatus.CLOSED.name()));
        long urgent = count(Wrappers.lambdaQuery(Ticket.class)
                .eq(Ticket::getPriority, "URGENT")
                .ne(Ticket::getStatus, TicketStatus.CLOSED.name()));
        long total = ticketMapper.selectCount(Wrappers.lambdaQuery(Ticket.class));
        return new TicketStatsVO(total, pending, processing, resolved, closed, urgent);
    }

    private long count(LambdaQueryWrapper<Ticket> wrapper) {
        Long value = ticketMapper.selectCount(wrapper);
        return value == null ? 0L : value;
    }

    private String normalize(java.util.Map<String, String> dict, String value, String fallback) {
        return Dicts.contains(dict, value) ? value : fallback;
    }

    /** 工单号：TK + 时间戳 + 3 位随机数，唯一索引兜底 */
    private String nextTicketNo() {
        return "TK" + TICKET_NO_FORMAT.format(LocalDateTime.now())
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
    }
}
