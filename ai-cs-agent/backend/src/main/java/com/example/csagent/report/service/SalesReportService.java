package com.example.csagent.report.service;

import com.example.csagent.report.vo.SalesDetailVO;
import com.example.csagent.report.vo.SalesReportVO;

import java.time.LocalDate;
import java.util.List;

/** 每日售货报表：按天汇总、当天明细、Excel 导出。 */
public interface SalesReportService {

    /**
     * 按粒度汇总。
     *
     * @param startDate   起始日期（含），为空则取近 14 天的第一天
     * @param endDate     结束日期（含），为空则取今天
     * @param granularity 聚合粒度 day / week / month / year，非法或空回退到 day
     */
    SalesReportVO daily(LocalDate startDate, LocalDate endDate, String granularity);

    /**
     * 明细列表。date 为空时返回区间内全部（导出用），非空时只返回那一天（页面下钻用）。
     */
    List<SalesDetailVO> details(LocalDate startDate, LocalDate endDate, LocalDate date, int limit);

    /** 导出 xlsx：Sheet1 按天汇总、Sheet2 售货明细，数据与 daily/details 完全同源 */
    byte[] export(LocalDate startDate, LocalDate endDate);

    /** 导出文件名（含区间），供 Controller 设置 Content-Disposition */
    String exportFileName(LocalDate startDate, LocalDate endDate);
}
