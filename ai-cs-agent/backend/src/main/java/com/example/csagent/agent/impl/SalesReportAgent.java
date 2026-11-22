package com.example.csagent.agent.impl;

import com.example.csagent.agent.core.AbstractAgent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentException;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.core.AgentStep;
import com.example.csagent.report.service.SalesReportService;
import com.example.csagent.report.vo.SalesReportVO;
import com.example.csagent.report.vo.SalesTotalsVO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 售货报表模块：运营问「最近卖得怎么样」时走这里。
 *
 * <p>口径完全复用 {@link SalesReportService}，不在这里重新算一遍：
 * 报表页、Excel 导出、智能体回答必须是同一个数，否则运营会质疑数据。
 *
 * <p>日期取值优先级：params 里显式的 startDate/endDate &gt; 默认近 7 天。
 * 不在这一层做自然语言日期解析（「上周三」这种），交给上层路由或人工参数，
 * 猜错日期比不猜更糟。
 */
@Component
public class SalesReportAgent extends AbstractAgent {

    public static final String AGENT_ID = "sales-report";

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "售货报表",
            "按日期区间汇总售货单数、件数、销售额、退款与净销售额",
            List.of("report.sales", "data.summary"), 15);

    private final SalesReportService salesReportService;

    public SalesReportAgent(SalesReportService salesReportService) {
        this.salesReportService = salesReportService;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected void validate(AgentRequest request) {
        // 报表允许「不写一句话、只传日期参数」：后台按钮就是这么调的
        boolean hasDate = request.param("startDate") != null || request.param("endDate") != null;
        if (request.text().isEmpty() && !hasDate) {
            throw AgentException.invalidInput("请说明要查的日期范围，或传 startDate / endDate 参数");
        }
    }

    @Override
    protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
        LocalDate end = parseDate(request.param("endDate"), LocalDate.now(), "endDate");
        LocalDate start = parseDate(request.param("startDate"), end.minusDays(6), "startDate");
        if (start.isAfter(end)) {
            throw AgentException.invalidInput("startDate 不能晚于 endDate");
        }

        long t0 = System.currentTimeMillis();
        SalesReportVO report = salesReportService.daily(start, end, "day");
        steps.add(AgentStep.ok("查询报表", start + " ~ " + end + "，共 " + report.rows().size() + " 天",
                System.currentTimeMillis() - t0));

        SalesTotalsVO totals = report.totals();
        String answer = String.format(
                "%s 至 %s 共 %d 天：售货 %d 单、%d 件，销售额 %s 元，退款 %s 元，净销售额 %s 元，涉及 %d 位客户。",
                start, end, totals.days(), totals.orderCount(), totals.quantity(),
                money(totals.amount()), money(totals.refundAmount()),
                money(totals.netAmount()), totals.customerCount());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("startDate", start.toString());
        data.put("endDate", end.toString());
        data.put("totals", totals);
        data.put("rows", report.rows());

        return new AgentResult(answer, data, List.copyOf(steps), null);
    }

    private static LocalDate parseDate(String value, LocalDate fallback, String field) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw AgentException.invalidInput(field + " 格式应为 yyyy-MM-dd，收到：" + value);
        }
    }

    private static String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
