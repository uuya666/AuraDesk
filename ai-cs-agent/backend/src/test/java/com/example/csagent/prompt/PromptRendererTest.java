package com.example.csagent.prompt;

import com.example.csagent.prompt.support.PromptRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 占位符渲染：替换、缺变量、选填、特殊字符。 */
class PromptRendererTest {

    @Test
    @DisplayName("全部变量给齐：占位符被替换，没有 missing")
    void replacesAll() {
        PromptRenderer.Result r = PromptRenderer.render(
                "客户说：{{message}}，预算 {{budget}} 元",
                Map.of("message", "想买咖啡机", "budget", "2000"),
                Set.of());

        assertThat(r.text()).isEqualTo("客户说：想买咖啡机，预算 2000 元");
        assertThat(r.missing()).isEmpty();
    }

    @Test
    @DisplayName("缺必填变量：保留 {{name}} 并报告缺口，不抛异常")
    void keepsPlaceholderWhenMissing() {
        PromptRenderer.Result r = PromptRenderer.render(
                "客户说：{{message}}，预算 {{budget}} 元",
                Map.of("message", "想买咖啡机"),
                Set.of());

        assertThat(r.text()).isEqualTo("客户说：想买咖啡机，预算 {{budget}} 元");
        assertThat(r.missing()).containsExactly("budget");
    }

    @Test
    @DisplayName("选填变量留空：替换成空串，不留占位符")
    void optionalBecomesEmpty() {
        PromptRenderer.Result r = PromptRenderer.render(
                "客服 {{customerName}}：{{message}}",
                Map.of("message", "你好"),
                Set.of("customerName"));

        assertThat(r.text()).isEqualTo("客服 ：你好");
        assertThat(r.missing()).isEmpty();
    }

    @Test
    @DisplayName("变量值里的 $ 和反斜杠按字面替换（appendReplacement 的坑）")
    void handlesDollarAndBackslash() {
        PromptRenderer.Result r = PromptRenderer.render(
                "价格：{{price}}",
                Map.of("price", "$1,299 \\ 含税"),
                Set.of());

        assertThat(r.text()).isEqualTo("价格：$1,299 \\ 含税");
    }

    @Test
    @DisplayName("占位符允许两侧空格，中文值原样保留")
    void handlesSpacesAndChinese() {
        PromptRenderer.Result r = PromptRenderer.render(
                "【需求】{{ message }}",
                Map.of("message", "  给爸妈买个泡脚盆  "),
                Set.of());

        assertThat(r.text()).isEqualTo("【需求】给爸妈买个泡脚盆");
    }

    @Test
    @DisplayName("placeholders 按首次出现去重，顺序稳定")
    void listsPlaceholders() {
        List<String> names = PromptRenderer.placeholders("{{a}} {{b}} {{a}}");
        assertThat(names).containsExactly("a", "b");
    }

    @Test
    @DisplayName("没有占位符的正文原样返回")
    void noPlaceholder() {
        PromptRenderer.Result r = PromptRenderer.render("你好", Map.of(), Set.of());
        assertThat(r.text()).isEqualTo("你好");
        assertThat(r.missing()).isEmpty();
    }
}
