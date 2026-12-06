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
import com.example.csagent.staff.entity.CsStaff;
import com.example.csagent.staff.service.StaffService;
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
    private final StaffService staffService;

    public TicketServiceImpl(TicketMapper ticketMapper,
                             CustomerService customerService,
                             StaffService staffService) {
        this.ticketMapper = ticketMapper;
        this.customerService = customerService;
        this.staffService = staffService;
    }

    @Override
    public PageResult<Ticket> page(int pageNum, int pageSize, String status, String priority, String keyword,
                                   Long assigneeId, Boolean unassigned) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        LambdaQueryWrapper<Ticket> wrapper = Wrappers.lambdaQuery(Ticket.class)
                .eq(StringUtils.hasText(status), Ticket::getStatus, status)
                .eq(StringUtils.hasText(priority), Ticket::getPriority, priority)
                .eq(assigneeId != null, Ticket::getAssigneeId, assigneeId)
                // 传了具体客服就不要再叠加「未指派」，否则两个条件互斥永远查不到
                .isNull(assigneeId == null && Boolean.TRUE.equals(unassigned), Ticket::getAssigneeId)
                .orderByDesc(Ticket::getCreatedAt);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Ticket::getTitle, kw)
                    .or().like(Ticket::getTicketNo, kw)
                    .or().like(Ticket::getCustomerName, kw)
                    .or().like(Ticket::getAssignee, kw));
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

        // 建单时就能指派：选了客服就一并进处理中，否则留在待处理池里等分配
        if (request.assigneeId() != null) {
            CsStaff staff = staffService.requireEnabled(request.assigneeId());
            ticket.setAssignee(Dicts.label(Dicts.STAFF_ROLE, staff.getRole()) + "-" + staff.getName());
            ticket.setAssigneeId(staff.getId());
            ticket.setStatus(TicketStatus.PROCESSING.name());
        } else {
            ticket.setAssignee(StringUtils.hasText(request.assignee()) ? request.assignee().trim() : null);
            ticket.setStatus(StringUtils.hasText(request.assignee())
                    ? TicketStatus.PROCESSING.name() : TicketStatus.PENDING.name());
        }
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

    /**
     * 指派处理人。
     *
     * <p>两种入口：客服账户（staffId，前端下拉）与自由文本（assignee，脚本/老调用方）。
     * 账户入口会校验在岗并写姓名快照，之后这个人停用了，工单上仍看得到当时是谁。
     */
    @Override
    public Ticket assign(Long id, Long staffId, String assignee) {
        Ticket ticket = require(id);
        if (TicketStatus.CLOSED.name().equals(ticket.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "已关闭的工单不能指派");
        }

        String name;
        Long targetStaffId = null;
        if (staffId != null) {
            CsStaff staff = staffService.requireEnabled(staffId);
            name = Dicts.label(Dicts.STAFF_ROLE, staff.getRole()) + "-" + staff.getName();
            targetStaffId = staff.getId();
        } else if (StringUtils.hasText(assignee)) {
            name = assignee.trim();
        } else {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择要指派的客服");
        }

        Ticket update = new Ticket();
        update.setId(id);
        update.setAssignee(name);
        update.setAssigneeId(targetStaffId);
        // 指派后自动进入处理中，省去客服再点一次
        if (TicketStatus.PENDING.name().equals(ticket.getStatus())) {
            update.setStatus(TicketStatus.PROCESSING.name());
        }
        ticketMapper.updateById(update);
        return require(id);
    }

    @Override
    public TicketStatsVO stats(Long assigneeId, Boolean unassigned) {
        long pending = count(statusWrapper(TicketStatus.PENDING, assigneeId, unassigned));
        long processing = count(statusWrapper(TicketStatus.PROCESSING, assigneeId, unassigned));
        long resolved = count(statusWrapper(TicketStatus.RESOLVED, assigneeId, unassigned));
        long closed = count(statusWrapper(TicketStatus.CLOSED, assigneeId, unassigned));
        long urgent = count(assigneeWrapper(assigneeId, unassigned)
                .eq(Ticket::getPriority, "URGENT")
                .ne(Ticket::getStatus, TicketStatus.CLOSED.name()));
        long total = count(assigneeWrapper(assigneeId, unassigned));
        return new TicketStatsVO(total, pending, processing, resolved, closed, urgent);
    }

    private LambdaQueryWrapper<Ticket> assigneeWrapper(Long assigneeId, Boolean unassigned) {
        return Wrappers.lambdaQuery(Ticket.class)
                .eq(assigneeId != null, Ticket::getAssigneeId, assigneeId)
                .isNull(assigneeId == null && Boolean.TRUE.equals(unassigned), Ticket::getAssigneeId);
    }

    private LambdaQueryWrapper<Ticket> statusWrapper(TicketStatus status, Long assigneeId, Boolean unassigned) {
        return assigneeWrapper(assigneeId, unassigned).eq(Ticket::getStatus, status.name());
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
