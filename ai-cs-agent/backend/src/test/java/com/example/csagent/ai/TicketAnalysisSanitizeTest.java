package com.example.csagent.ai;

import com.example.csagent.ai.model.TicketAnalysis;
import com.example.csagent.common.Dicts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 工单归类结果的字典降级与截断，不依赖大模型。 */
class TicketAnalysisSanitizeTest {

    @Test
    @DisplayName("英文枚举原样保留")
    void keepsCanonicalCodes() {
        TicketAnalysis out = sanitize(new TicketAnalysis("REFUND", "HIGH", "退款未到账", "订单 SO1 退款五天未到账"));
        assertThat(out.category()).isEqualTo("REFUND");
        assertThat(out.priority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("大小写与中文标签都能对上字典")
    void mapsAliases() {
        TicketAnalysis mixed = sanitize(new TicketAnalysis("refund", "紧急", "标题", "摘要"));
        assertThat(mixed.category()).isEqualTo("REFUND");
        assertThat(mixed.priority()).isEqualTo("URGENT");

        TicketAnalysis label = sanitize(new TicketAnalysis("退款售后", "高", "标题", "摘要"));
        assertThat(label.category()).isEqualTo("REFUND");
        assertThat(label.priority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("非法枚举降级，超长标题摘要截断")
    void fallsBackAndClips() {
        String longTitle = "这是一个远远超过三十个汉字限制的工单标题需要被截断处理";
        String longSummary = "摘要".repeat(80);
        TicketAnalysis out = sanitize(new TicketAnalysis("退款", "super", longTitle, longSummary));
        assertThat(out.category()).isEqualTo("OTHER");
        assertThat(out.priority()).isEqualTo("MEDIUM");
        assertThat(out.title()).hasSize(30);
        assertThat(out.summary()).hasSize(100);
    }

    private static TicketAnalysis sanitize(TicketAnalysis raw) {
        String category = normalizeDict(raw.category(), Dicts.TICKET_CATEGORY, "OTHER");
        String priority = normalizeDict(raw.priority(), Dicts.TICKET_PRIORITY, "MEDIUM");
        return new TicketAnalysis(category, priority, clip(raw.title(), 30), clip(raw.summary(), 100));
    }

    private static String normalizeDict(String value, Map<String, String> dict, String fallback) {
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
        return fallback;
    }

    private static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max);
    }
}
