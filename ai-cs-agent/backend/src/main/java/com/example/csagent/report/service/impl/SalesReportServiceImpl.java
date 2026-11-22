package com.example.csagent.report.service.impl;

import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.report.dto.SalesDayAgg;
import com.example.csagent.report.dto.SalesDetailRow;
import com.example.csagent.report.dto.SalesQtyAgg;
import com.example.csagent.report.mapper.SalesReportMapper;
import com.example.csagent.report.service.SalesReportService;
import com.example.csagent.report.support.SalesExcelWriter;
import com.example.csagent.report.support.Granularity;
import com.example.csagent.report.vo.DailySalesVO;
import com.example.csagent.report.vo.SalesDetailVO;
import com.example.csagent.report.vo.SalesReportVO;
import com.example.csagent.report.vo.SalesTotalsVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 每日售货报表实现。
 *
 * <p>口径（页面顶部也有一句说明，两边必须一致）：
 * <ul>
 *   <li>「售货」= 已付款、已发货、已签收、已完成、退款中，五种状态都算卖出去过；</li>
 *   <li>归日看 <b>支付时间</b>（早期数据没支付时间就退回下单时间），不是看下单时间；</li>
 *   <li>退款中的金额单列一列，<b>不计入净销售额</b>（净额 = 销售额 − 退款金额）。</li>
 * </ul>
 *
 * <p>区间默认近 14 天，最长 92 天：再长就不是「日报」了，而且逐日补零会让表太长。
 */
@Service
public class SalesReportServiceImpl implements SalesReportService {

    /** 不传日期时看最近多少天（含今天） */
    private static final int DEFAULT_DAYS = 14;
    /** 查询区间上限 */
    private static final int MAX_DAYS = 92;
    /** 页面下钻时单日明细上限 */
    private static final int DETAIL_LIMIT = 500;
    /** 导出时明细上限，防止一次拖出几十万行把内存打满 */
    private static final int EXPORT_LIMIT = 5000;

    private final SalesReportMapper salesReportMapper;

    public SalesReportServiceImpl(SalesReportMapper salesReportMapper) {
        this.salesReportMapper = salesReportMapper;
    }

    @Override
    public SalesReportVO daily(LocalDate startDate, LocalDate endDate, String granularity) {
        DateRange range = resolveRange(startDate, endDate);
        Granularity g = Granularity.of(granularity);

        Map<LocalDate, SalesDayAgg> amounts = new HashMap<>();
        // Mapper 的 OGNL 分支使用大写枚举名；code() 是接口用的小写值，二者不能混用。
        for (SalesDayAgg agg : salesReportMapper.periodAgg(range.start(), range.end(), g.name())) {
            amounts.put(agg.getDay(), agg);
        }
        Map<LocalDate, Long> quantities = new HashMap<>();
        for (SalesQtyAgg agg : salesReportMapper.periodQty(range.start(), range.end(), g.name())) {
            quantities.put(agg.getDay(), agg.getQuantity() == null ? 0L : agg.getQuantity());
        }

        List<DailySalesVO> rows = new ArrayList<>();
        long orderCount = 0;
        long quantity = 0;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;

        // 逐周期补零：没有单子的周期也占一行，表格不会因为缺日期而忽长忽短
        for (LocalDate day = range.start(); !day.isAfter(range.end()); ) {
            LocalDate bucket = g.periodStart(day);
            SalesDayAgg agg = amounts.get(bucket);
            long dayOrders = agg == null || agg.getOrderCount() == null ? 0L : agg.getOrderCount();
            long dayCustomers = agg == null || agg.getCustomerCount() == null ? 0L : agg.getCustomerCount();
            BigDecimal dayAmount = agg == null ? BigDecimal.ZERO : nvl(agg.getAmount());
            BigDecimal dayRefund = agg == null ? BigDecimal.ZERO : nvl(agg.getRefundAmount());
            long dayQuantity = quantities.getOrDefault(bucket, 0L);

            rows.add(new DailySalesVO(bucket, labelFor(bucket, g, range.end()), dayOrders, dayQuantity,
                    dayAmount, dayRefund, dayAmount.subtract(dayRefund), dayCustomers));

            orderCount += dayOrders;
            quantity += dayQuantity;
            amount = amount.add(dayAmount);
            refundAmount = refundAmount.add(dayRefund);

            // 跨到下一个周期：按天就 +1，周/月/年直接跳到下一周期的第一天
            day = g == Granularity.DAY ? day.plusDays(1) : nextBucket(day, g);
        }

        // 表格最近的在最上面；合计行由前端放在表头下方，不跟行顺序走
        rows.sort(Comparator.comparing(DailySalesVO::date).reversed());

        SalesTotalsVO totals = new SalesTotalsVO(
                orderCount, quantity, amount, refundAmount, amount.subtract(refundAmount),
                salesReportMapper.countCustomers(range.start(), range.end()), rows.size());

        return new SalesReportVO(range.start(), range.end(), totals, rows);
    }

    /** 下一个周期的第一天：天粒度已单独处理，这里只给周/月/年用 */
    private LocalDate nextBucket(LocalDate bucket, Granularity g) {
        return switch (g) {
            case WEEK -> bucket.plusWeeks(1);
            case MONTH -> bucket.plusMonths(1);
            case YEAR -> bucket.plusYears(1);
            default -> bucket.plusDays(1);
        };
    }

    /** 周期的展示标签：天=yyyy-MM-dd，周=起~止（MM-dd，末尾不超出查询区间），月=yyyy-MM，年=yyyy */
    private String labelFor(LocalDate bucket, Granularity g, LocalDate rangeEnd) {
        return switch (g) {
            case DAY -> bucket.toString();
            case WEEK -> {
                LocalDate end = bucket.plusDays(6);
                if (end.isAfter(rangeEnd)) end = rangeEnd;
                yield fmtMd(bucket) + " ~ " + fmtMd(end);
            }
            case MONTH -> bucket.getYear() + "-" + String.format("%02d", bucket.getMonthValue());
            case YEAR -> String.valueOf(bucket.getYear());
        };
    }

    private String fmtMd(LocalDate d) {
        return String.format("%02d-%02d", d.getMonthValue(), d.getDayOfMonth());
    }

    @Override
    public List<SalesDetailVO> details(LocalDate startDate, LocalDate endDate, LocalDate date, int limit) {
        // 指定了某一天就以那天为准：页面下钻可能点的是 14 天窗口之外的旧日期
        DateRange range = date != null
                ? new DateRange(date, date)
                : resolveRange(startDate, endDate);
        int safeLimit = limit <= 0 ? DETAIL_LIMIT : Math.min(limit, DETAIL_LIMIT);
        return toVOs(salesReportMapper.details(range.start(), range.end(), date, safeLimit));
    }

    @Override
    public byte[] export(LocalDate startDate, LocalDate endDate) {
        DateRange range = resolveRange(startDate, endDate);
        SalesReportVO report = daily(range.start(), range.end(), "day");
        List<SalesDetailVO> details = toVOs(
                salesReportMapper.details(range.start(), range.end(), null, EXPORT_LIMIT));
        return SalesExcelWriter.write(report, details);
    }

    @Override
    public String exportFileName(LocalDate startDate, LocalDate endDate) {
        DateRange range = resolveRange(startDate, endDate);
        return "每日售货-" + range.start() + "_" + range.end() + ".xlsx";
    }

    private List<SalesDetailVO> toVOs(List<SalesDetailRow> rows) {
        List<SalesDetailVO> list = new ArrayList<>(rows.size());
        for (SalesDetailRow row : rows) {
            list.add(new SalesDetailVO(
                    row.getOrderNo(),
                    row.getCustomerName(),
                    row.getProductName(),
                    row.getQuantity() == null ? 0L : row.getQuantity(),
                    nvl(row.getAmount()),
                    row.getStatus(),
                    Dicts.ORDER_STATUS.getOrDefault(row.getStatus(), row.getStatus()),
                    row.getPayTime(),
                    row.getCreatedAt()));
        }
        return list;
    }

    /** 起止日期兜底与校验：默认近 14 天、结束不晚于今天、最长 92 天、起不能大于止 */
    private DateRange resolveRange(LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(DEFAULT_DAYS - 1L) : startDate;

        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_DAYS) {
            throw new BizException(ErrorCode.BAD_REQUEST, "日期范围不能超过 " + MAX_DAYS + " 天，当前 " + days + " 天");
        }
        return new DateRange(start, end);
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private record DateRange(LocalDate start, LocalDate end) {
    }
}
