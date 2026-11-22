package com.example.csagent.report;

import com.example.csagent.report.dto.SalesDayAgg;
import com.example.csagent.report.dto.SalesQtyAgg;
import com.example.csagent.report.mapper.SalesReportMapper;
import com.example.csagent.report.service.impl.SalesReportServiceImpl;
import com.example.csagent.report.support.Granularity;
import com.example.csagent.report.vo.SalesReportVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SalesReportServiceImplTest {

    @Test
    @DisplayName("日周月年都向 Mapper 传大写枚举名，且汇总不丢聚合行")
    void passesEnumNamesAndKeepsPeriodTotals() {
        SalesReportMapper mapper = mock(SalesReportMapper.class);
        SalesReportServiceImpl service = new SalesReportServiceImpl(mapper);
        LocalDate start = LocalDate.of(2026, 11, 16);
        LocalDate end = LocalDate.of(2026, 11, 22);

        when(mapper.periodAgg(any(), any(), anyString())).thenAnswer(invocation -> {
            String granularity = invocation.getArgument(2);
            return List.of(amountRow(bucket(granularity)));
        });
        when(mapper.periodQty(any(), any(), anyString())).thenAnswer(invocation -> {
            String granularity = invocation.getArgument(2);
            SalesQtyAgg row = new SalesQtyAgg();
            row.setDay(bucket(granularity));
            row.setQuantity(9L);
            return List.of(row);
        });
        when(mapper.countCustomers(start, end)).thenReturn(1L);

        for (String granularity : List.of("day", "week", "month", "year")) {
            SalesReportVO report = service.daily(start, end, granularity);
            assertThat(report.totals().orderCount()).isEqualTo(5L);
            assertThat(report.totals().quantity()).isEqualTo(9L);
            assertThat(report.totals().amount()).isEqualByComparingTo("100.00");
            assertThat(report.totals().refundAmount()).isEqualByComparingTo("10.00");
            assertThat(report.totals().netAmount()).isEqualByComparingTo("90.00");
        }

        ArgumentCaptor<String> amountGranularity = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> quantityGranularity = ArgumentCaptor.forClass(String.class);
        verify(mapper, times(4)).periodAgg(any(), any(), amountGranularity.capture());
        verify(mapper, times(4)).periodQty(any(), any(), quantityGranularity.capture());
        List<String> expected = List.of("DAY", "WEEK", "MONTH", "YEAR");
        assertThat(amountGranularity.getAllValues()).containsExactlyElementsOf(expected);
        assertThat(quantityGranularity.getAllValues()).containsExactlyElementsOf(expected);
    }

    private static LocalDate bucket(String granularity) {
        LocalDate date = LocalDate.of(2026, 11, 16);
        return Granularity.valueOf(granularity).periodStart(date);
    }

    private static SalesDayAgg amountRow(LocalDate day) {
        SalesDayAgg row = new SalesDayAgg();
        row.setDay(day);
        row.setOrderCount(5L);
        row.setCustomerCount(1L);
        row.setAmount(new BigDecimal("100.00"));
        row.setRefundAmount(new BigDecimal("10.00"));
        return row;
    }
}
