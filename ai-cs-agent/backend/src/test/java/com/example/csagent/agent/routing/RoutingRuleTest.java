package com.example.csagent.agent.routing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 规则本体：命中判定与打分。
 *
 * <p>这两件事决定了「同一句话为什么会走到某个模块」，改动这里必须先过这组用例。
 */
class RoutingRuleTest {

    @Test
    @DisplayName("关键词命中：不分大小写、包含即算")
    void keywordMatches() {
        RoutingRule rule = RoutingRule.keyword("r1", "报表", "sales-report", 80, null, "销售额", "Sales");

        assertThat(rule.matches("帮我看下本周销售额")).isTrue();
        assertThat(rule.matches("monthly SALES report")).isTrue();
        assertThat(rule.matches("我要退货")).isFalse();
    }

    @Test
    @DisplayName("空文本不命中任何规则，避免默认参数把请求误路由")
    void blankTextNeverMatches() {
        RoutingRule rule = RoutingRule.keyword("r1", "报表", "sales-report", 80, null, "销售额");

        assertThat(rule.matches(null)).isFalse();
        assertThat(rule.matches("   ")).isFalse();
        assertThat(rule.score("")).isZero();
    }

    @Test
    @DisplayName("正则命中：用于单号、日期这类结构特征")
    void regexMatches() {
        RoutingRule rule = new RoutingRule("r1", "订单", "order", 60, true,
                List.of(), "SO\\d{6,}", null);

        assertThat(rule.matches("帮我查下 SO20261121001 到哪了")).isTrue();
        assertThat(rule.matches("帮我查下订单到哪了")).isFalse();
    }

    @Test
    @DisplayName("正则写错只让这条规则失效，不能抛到路由链路")
    void invalidRegexIsIgnored() {
        RoutingRule rule = new RoutingRule("r1", "坏正则", "x", 60, true,
                List.of(), "([unclosed", null);

        assertThat(rule.matches("任意文本")).isFalse();
    }

    @Test
    @DisplayName("打分 = 优先级 + 命中关键词数×5 + 正则×10")
    void scoreFormula() {
        RoutingRule rule = new RoutingRule("r1", "报表", "sales-report", 80, true,
                List.of("销售额", "营业额"), "20\\d{2}-\\d{2}", null);

        // 命中 2 个关键词 + 正则
        assertThat(rule.score("2026-11 的销售额和营业额")).isEqualTo(80 + 10 + 10);
        // 只命中 1 个关键词
        assertThat(rule.score("销售额多少")).isEqualTo(80 + 5);
    }

    @Test
    @DisplayName("关键词里的空白项会被过滤，不产生「任何文本都命中」的幽灵规则")
    void blankKeywordsAreDropped() {
        RoutingRule rule = new RoutingRule("r1", "x", "y", 10, true,
                List.of(" ", "", " 推荐 "), null, null);

        assertThat(rule.keywords()).containsExactly("推荐");
        assertThat(rule.matches("随便说点什么")).isFalse();
    }
}
