package com.example.csagent.report.support;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * 售货报表的聚合粒度：日 / 周 / 月 / 年。
 *
 * <p>周按 ISO 周（周一为一周起点）归组，periodStart 统一取该周期的第一天
 * （周=周一、月=1 号、年=1 月 1 号），这样前端表格、图表都能拿 {@code date}
 * 当横坐标，{@code label} 当展示文字，不用再按粒度各写一套。
 */
public enum Granularity {

    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year");

    private final String code;

    Granularity(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** 解析粒度参数：大小写不敏感，非法或空一律回退到按天（不报错，保证接口向后兼容） */
    public static Granularity of(String value) {
        if (value == null || value.isBlank()) {
            return DAY;
        }
        for (Granularity g : values()) {
            if (g.code.equalsIgnoreCase(value.trim())) {
                return g;
            }
        }
        return DAY;
    }

    /**
     * 该周期下、包含 {@code date} 的周期起始日。
     * 用于把「某一天的金额」归到它所属的周 / 月 / 年桶里（Java 层补零 / 归组用）。
     */
    public LocalDate periodStart(LocalDate date) {
        return switch (this) {
            case DAY -> date;
            case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> date.withDayOfMonth(1);
            case YEAR -> date.withDayOfYear(1);
        };
    }
}
