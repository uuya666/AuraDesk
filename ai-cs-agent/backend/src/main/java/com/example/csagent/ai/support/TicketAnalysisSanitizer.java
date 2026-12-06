package com.example.csagent.ai.support;

import com.example.csagent.ai.model.TicketAnalysis;
import com.example.csagent.common.Dicts;

import java.util.Locale;
import java.util.Map;

/**
 * 把模型给出的工单归类结果对齐到系统字典：非法枚举降级，超长标题/摘要截断。
 */
public final class TicketAnalysisSanitizer {

    private TicketAnalysisSanitizer() {
    }

    public static TicketAnalysis sanitize(TicketAnalysis raw) {
        if (raw == null) {
            return new TicketAnalysis("OTHER", "MEDIUM", "", "");
        }
        String category = normalizeDict(raw.category(), Dicts.TICKET_CATEGORY, "OTHER");
        String priority = normalizeDict(raw.priority(), Dicts.TICKET_PRIORITY, "MEDIUM");
        return new TicketAnalysis(category, priority, clip(raw.title(), 30), clip(raw.summary(), 100));
    }

    static String normalizeDict(String value, Map<String, String> dict, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        if (Dicts.contains(dict, trimmed)) {
            return trimmed;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (Dicts.contains(dict, upper)) {
            return upper;
        }
        for (Map.Entry<String, String> entry : dict.entrySet()) {
            if (entry.getValue().equals(trimmed) || entry.getKey().equalsIgnoreCase(trimmed)) {
                return entry.getKey();
            }
        }
        if (dict == Dicts.TICKET_CATEGORY) {
            return switch (trimmed) {
                case "订单", "订单问题" -> "ORDER";
                case "物流", "快递", "物流问题" -> "LOGISTICS";
                case "退款", "售后", "退货" -> "REFUND";
                case "商品", "质量", "商品问题" -> "PRODUCT";
                default -> fallback;
            };
        }
        if (dict == Dicts.TICKET_PRIORITY) {
            return switch (trimmed) {
                case "低" -> "LOW";
                case "中", "中等" -> "MEDIUM";
                case "高" -> "HIGH";
                case "紧急", "加急" -> "URGENT";
                default -> fallback;
            };
        }
        return fallback;
    }

    static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max);
    }
}
