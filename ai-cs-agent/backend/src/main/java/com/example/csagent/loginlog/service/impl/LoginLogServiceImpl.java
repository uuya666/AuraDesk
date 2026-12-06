package com.example.csagent.loginlog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import com.example.csagent.loginlog.entity.LoginLog;
import com.example.csagent.loginlog.mapper.LoginLogMapper;
import com.example.csagent.loginlog.service.LoginLogService;
import com.example.csagent.loginlog.vo.LoginLogStatsVO;
import com.example.csagent.loginlog.vo.LoginLogVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

@Service
public class LoginLogServiceImpl implements LoginLogService {

    private static final Logger log = LoggerFactory.getLogger(LoginLogServiceImpl.class);

    private static final int MAX_ACCOUNT = 64;
    private static final int MAX_REASON = 255;
    private static final int MAX_UA = 255;

    private final LoginLogMapper loginLogMapper;
    private final CustomerMapper customerMapper;

    public LoginLogServiceImpl(LoginLogMapper loginLogMapper, CustomerMapper customerMapper) {
        this.loginLogMapper = loginLogMapper;
        this.customerMapper = customerMapper;
    }

    /**
     * 写入日志。
     *
     * <p>同步 insert，理由同操作日志：一条 INSERT 不到 1ms，换来「进程被 kill 也不丢刚发生的那次登录」。
     * 异常一律吞掉——日志写不进去不能把用户挡在门外。
     */
    @Override
    public void record(LoginLog row) {
        if (row == null) {
            return;
        }
        try {
            row.setAccount(trim(row.getAccount(), MAX_ACCOUNT));
            row.setReason(trim(row.getReason(), MAX_REASON));
            row.setUserAgent(trim(row.getUserAgent(), MAX_UA));
            fillCustomer(row);
            if (row.getCreatedAt() == null) {
                row.setCreatedAt(LocalDateTime.now());
            }
            loginLogMapper.insert(row);
        } catch (Exception e) {
            log.warn("登录日志写入失败: {}", e.getMessage());
        }
    }

    /**
     * 补用户快照。
     *
     * <p>失败记录只知道「输入的账号」：登录接口对「查无此人」和「口令错」返回同一句提示，
     * 异常里不带用户信息，所以这里按输入值反查一次，让日志能看出「是哪个已有账号被试错」。
     * 查不到就留空，不做任何猜测。
     */
    private void fillCustomer(LoginLog row) {
        if (row.getCustomerId() != null) {
            Customer customer = customerMapper.selectById(row.getCustomerId());
            if (customer != null) {
                row.setCustomerName(customer.getName());
                row.setCustomerLevel(customer.getLevel());
                // 退出登录时前端没带账号，用账号快照补上，日志里才看得出「谁退出的」
                if (!StringUtils.hasText(row.getAccount())) {
                    row.setAccount(customer.getAccount() != null ? customer.getAccount() : customer.getPhone());
                }
            }
            return;
        }
        if (!StringUtils.hasText(row.getAccount())) {
            return;
        }
        String account = row.getAccount().trim();
        Customer customer = customerMapper.selectOne(Wrappers.<Customer>lambdaQuery()
                .eq(Customer::getPhone, account)
                .last("LIMIT 1"));
        if (customer == null) {
            customer = customerMapper.selectOne(Wrappers.<Customer>lambdaQuery()
                    .eq(Customer::getAccount, account)
                    .last("LIMIT 1"));
        }
        if (customer != null) {
            row.setCustomerId(customer.getId());
            row.setCustomerName(customer.getName());
            row.setCustomerLevel(customer.getLevel());
        }
    }

    @Override
    public PageResult<LoginLogVO> page(int pageNum, int pageSize, String action,
                                       Integer success, String keyword, String from, String to) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        LambdaQueryWrapper<LoginLog> wrapper = Wrappers.lambdaQuery(LoginLog.class)
                .eq(StringUtils.hasText(action), LoginLog::getAction, action)
                .eq(success != null, LoginLog::getSuccess, success)
                // 结束日期用「次日零点 + lt」，避免丢掉最后一秒里的记录
                .ge(startOf(from) != null, LoginLog::getCreatedAt, startOf(from))
                .lt(nextDayOf(to) != null, LoginLog::getCreatedAt, nextDayOf(to))
                .orderByDesc(LoginLog::getCreatedAt)
                .orderByDesc(LoginLog::getId);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(LoginLog::getAccount, kw)
                    .or().like(LoginLog::getCustomerName, kw)
                    .or().like(LoginLog::getIp, kw)
                    .or().like(LoginLog::getReason, kw));
        }

        IPage<LoginLog> result = loginLogMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<LoginLogVO> list = result.getRecords().stream().map(this::toVo).toList();
        return PageResult.of(list, result.getTotal(), safePageNum, safePageSize);
    }

    @Override
    public LoginLogStatsVO stats() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long total = loginLogMapper.selectCount(null);
        long today = loginLogMapper.selectCount(Wrappers.lambdaQuery(LoginLog.class)
                .ge(LoginLog::getCreatedAt, todayStart));
        long failedToday = loginLogMapper.selectCount(Wrappers.lambdaQuery(LoginLog.class)
                .ge(LoginLog::getCreatedAt, todayStart)
                .eq(LoginLog::getSuccess, 0));
        long users = loginLogMapper.countLoginUsersSince(todayStart);
        return new LoginLogStatsVO(total, today, failedToday, users);
    }

    private LoginLogVO toVo(LoginLog row) {
        return new LoginLogVO(
                row.getId(),
                row.getAccount(),
                row.getCustomerId(),
                row.getCustomerName(),
                row.getCustomerLevel(),
                row.getLoginType(),
                row.getAction(),
                row.getSuccess(),
                row.getReasonCode(),
                row.getReason(),
                row.getIp(),
                row.getUserAgent(),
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

    /** 日期格式不对就当作没传：查询页容错比报 400 更符合使用习惯 */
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

    private String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }
}
