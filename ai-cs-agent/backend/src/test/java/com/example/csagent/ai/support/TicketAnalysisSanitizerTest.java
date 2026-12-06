package com.example.csagent.ai.support;

import com.example.csagent.ai.model.TicketAnalysis;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 工单归类结果的字典降级与截断，不依赖大模型。 */
class TicketAnalysisSanitizerTest {

    @Test
    @DisplayName("英文枚举原样保留")
    void keepsCanonicalCodes() {
        TicketAnalysis out = TicketAnalysisSanitizer.sanitize(
                new TicketAnalysis("REFUND", "HIGH", "退款未到账", "订单 SO1 退款五天未到账"));
        assertThat(out.category()).isEqualTo("REFUND");
        assertThat(out.priority()).isEqualTo("HIGH");
        assertThat(out.title()).isEqualTo("退款未到账");
    }

    @Test
    @DisplayName("大小写与中文标签都能对上字典")
    void mapsAliases() {
        TicketAnalysis mixed = TicketAnalysisSanitizer.sanitize(
                new TicketAnalysis("refund", "紧急", "标题", "摘要"));
        assertThat(mixed.category()).isEqualTo("REFUND");
        assertThat(mixed.priority()).isEqualTo("URGENT");

        TicketAnalysis label = TicketAnalysisSanitizer.sanitize(
                new TicketAnalysis("退款售后", "高", "标题", "摘要"));
        assertThat(label.category()).isEqualTo("REFUND");
        assertThat(label.priority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("非法枚举降级，超长标题摘要截断")
    void fallsBackAndClips() {
        String longTitle = "这是一个远远超过三十个汉字限制的工单标题需要被截断处理ABCDEF";
        String longSummary = "摘要".repeat(80);
        TicketAnalysis alias = TicketAnalysisSanitizer.sanitize(
                new TicketAnalysis("退款", "super", "短标题", "短摘要"));
        assertThat(alias.category()).isEqualTo("REFUND");
        assertThat(alias.priority()).isEqualTo("MEDIUM");

        TicketAnalysis out = TicketAnalysisSanitizer.sanitize(
                new TicketAnalysis("nonsense", "super", longTitle, longSummary));
        assertThat(out.category()).isEqualTo("OTHER");
        assertThat(out.priority()).isEqualTo("MEDIUM");
        assertThat(out.title()).hasSize(30);
        assertThat(out.summary()).hasSize(100);
    }

    @Test
    @DisplayName("空结果给默认分类和优先级")
    void nullRawUsesDefaults() {
        TicketAnalysis out = TicketAnalysisSanitizer.sanitize(null);
        assertThat(out.category()).isEqualTo("OTHER");
        assertThat(out.priority()).isEqualTo("MEDIUM");
        assertThat(out.title()).isEmpty();
        assertThat(out.summary()).isEmpty();
    }
}
