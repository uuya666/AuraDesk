package com.example.csagent.oplog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import com.example.csagent.oplog.entity.OperationLog;
import com.example.csagent.oplog.mapper.OperationLogMapper;
import com.example.csagent.oplog.service.OperationLogService;
import com.example.csagent.oplog.vo.OperationLogStatsVO;
import com.example.csagent.oplog.vo.OperationLogVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

@Service
public class OperationLogServiceImpl implements OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogServiceImpl.class);

    private final OperationLogMapper operationLogMapper;
    private final CustomerMapper customerMapper;

    public OperationLogServiceImpl(OperationLogMapper operationLogMapper, CustomerMapper customerMapper) {
        this.operationLogMapper = operationLogMapper;
        this.customerMapper = customerMapper;
    }

    /**
     * 写入日志。
     *
     * <p>同步 insert：一条日志不到 1ms，换来「进程被 kill 也不丢刚做完的那条」；
     * 异步方案要引 @EnableAsync 和线程池，而且停机时队列里的记录会静默丢失，
     * 审计场景下不可接受。异常一律吞掉——日志写不进去不能连累业务。
     */
    @Override
    public void record(OperationLog row) {
        if (row == null) {
            return;
        }
        try {
            fillOperator(row);
            if (row.getCreatedAt() == null) {
                row.setCreatedAt(LocalDateTime.now());
            }
            operationLogMapper.insert(row);
        } catch (Exception e) {
            log.warn("操作日志写入失败: {}", e.getMessage());
        }
    }

    /** 操作人姓名/等级走快照：账号改名、停用后历史日志仍然可读 */
    private void fillOperator(OperationLog row) {
        if (row.getOperatorId() == null || StringUtils.hasText(row.getOperatorName())) {
            return;
        }
        Customer customer = customerMapper.selectById(row.getOperatorId());
        if (customer != null) {
            row.setOperatorName(customer.getName());
            row.setOperatorLevel(customer.getLevel());
        }
    }

    @Override
    public PageResult<OperationLogVO> page(int pageNum, int pageSize, String module, String action,
                                           Integer success, String keyword, String from, String to) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        LambdaQueryWrapper<OperationLog> wrapper = Wrappers.lambdaQuery(OperationLog.class)
                .eq(StringUtils.hasText(module), OperationLog::getModule, module)
                .eq(StringUtils.hasText(action), OperationLog::getAction, action)
                .eq(success != null, OperationLog::getSuccess, success)
                // 结束日期用「次日零点 + lt」而不是 23:59:59，避免丢掉最后一秒里的记录
                .ge(startOf(from) != null, OperationLog::getCreatedAt, startOf(from))
                .lt(startOf(to) != null, OperationLog::getCreatedAt, nextDayOf(to))
                .orderByDesc(OperationLog::getCreatedAt)
                .orderByDesc(OperationLog::getId);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(OperationLog::getOperatorName, kw)
                    .or().like(OperationLog::getDetail, kw)
                    .or().like(OperationLog::getUri, kw)
                    .or().like(OperationLog::getIp, kw));
        }

        IPage<OperationLog> result = operationLogMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<OperationLogVO> list = result.getRecords().stream().map(this::toVo).toList();
        return PageResult.of(list, result.getTotal(), safePageNum, safePageSize);
    }

    @Override
    public OperationLogStatsVO stats() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long total = operationLogMapper.selectCount(null);
        long today = operationLogMapper.selectCount(Wrappers.lambdaQuery(OperationLog.class)
                .ge(OperationLog::getCreatedAt, todayStart));
        long failed = operationLogMapper.selectCount(Wrappers.lambdaQuery(OperationLog.class)
                .eq(OperationLog::getSuccess, 0));
        long operators = operationLogMapper.countOperatorsSince(todayStart);
        return new OperationLogStatsVO(total, today, failed, operators);
    }

    private OperationLogVO toVo(OperationLog row) {
        return new OperationLogVO(
                row.getId(),
                row.getOperatorId(),
                row.getOperatorName(),
                row.getOperatorLevel(),
                row.getModule(),
                row.getAction(),
                row.getDetail(),
                row.getUri(),
                row.getHttpMethod(),
                row.getIp(),
                row.getUserAgent(),
                row.getSuccess(),
                row.getErrorMsg(),
                row.getCostMs(),
                row.getCreatedAt());
    }

    private LocalDateTime startOf(String date) {
        LocalDate parsed = parseDate(date);
        return parsed == null ? null : parsed.atStartOfDay();
    }

    private LocalDateTime nextDayOf(String date) {
        LocalDate parsed = parseDate(date);
        return parsed == null ? null : parsed.plusDays(1).atStartOfDay();
    }

    /** 日期格式不对就当作没传：筛选条件容错比报 400 更符合查询页的使用习惯 */
    private LocalDate parseDate(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
