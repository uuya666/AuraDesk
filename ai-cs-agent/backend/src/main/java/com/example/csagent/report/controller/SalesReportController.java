package com.example.csagent.report.controller;

import com.example.csagent.common.R;
import com.example.csagent.report.service.SalesReportService;
import com.example.csagent.report.vo.SalesDetailVO;
import com.example.csagent.report.vo.SalesReportVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 报表接口：每日售货的汇总、明细与 Excel 导出。
 *
 * <p>三个接口同源：导出内部调的就是 daily + details，页面上看到的数字与下载的文件一定对得上。
 */
@Tag(name = "10. 报表", description = "每日售货：按天汇总、当天明细、导出 Excel")
@RestController
@RequestMapping("/api/reports/sales")
public class SalesReportController {

    private final SalesReportService salesReportService;

    public SalesReportController(SalesReportService salesReportService) {
        this.salesReportService = salesReportService;
    }

    @Operation(summary = "售货汇总",
            description = "按支付时间归日（缺支付时间用下单时间）；退款中单列、不计入净销售额。granularity 支持 day/week/month/year（默认 day），按周/月/年切换聚合粒度。日期不传默认近 14 天，区间上限 92 天")
    @GetMapping("/daily")
    public R<SalesReportVO> daily(
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(name = "granularity", required = false, defaultValue = "day")
            String granularity) {
        return R.ok(salesReportService.daily(startDate, endDate, granularity));
    }

    @Operation(summary = "某天售货明细",
            description = "传 date 只看那一天（页面点开汇总行用）；不传则按 startDate/endDate 返回区间内明细，最多 500 条")
    @GetMapping("/details")
    public R<List<SalesDetailVO>> details(
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "limit", defaultValue = "500") int limit) {
        return R.ok(salesReportService.details(startDate, endDate, date, limit));
    }

    @Operation(summary = "导出每日售货 Excel",
            description = "xlsx 两个 Sheet：按天汇总（含合计行）、售货明细；文件名带日期区间，可直接给财务")
    @GetMapping("/export")
    public ResponseEntity<Resource> export(
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {

        byte[] bytes = salesReportService.export(startDate, endDate);
        String fileName = salesReportService.exportFileName(startDate, endDate);

        // 中文文件名走 RFC 5987（filename*），只给 filename= 会被浏览器按 ISO-8859-1 解成乱码
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(bytes.length)
                .body(new ByteArrayResource(bytes));
    }
}
