package com.example.csagent.recommend.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 规范化后的需求画像：解析器的统一产物，也是匹配打分的唯一输入。
 *
 * <p>不管来源是 LLM 还是规则，下游只认这个结构——这样「模型挂了退规则」不需要
 * 在打分逻辑里写第二套 if。
 *
 * @param source {@code LLM} 或 {@code RULE}，用于在出参里标注是否降级
 */
public record NeedProfile(
        String category,
        List<String> keywords,
        List<String> requirements,
        List<String> excludes,
        BigDecimal budgetMin,
        BigDecimal budgetMax,
        String scene,
        String source
) {

    public static final String SOURCE_LLM = "LLM";
    public static final String SOURCE_RULE = "RULE";

    public NeedProfile {
        category = category == null ? "" : category.trim();
        keywords = clean(keywords);
        requirements = clean(requirements);
        excludes = clean(excludes);
        scene = scene == null ? "" : scene.trim();
        source = source == null || source.isBlank() ? SOURCE_RULE : source;
    }

    /** 去空、去重、限长：模型偶尔会把整句话当关键词塞进来 */
    private static List<String> clean(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (!trimmed.isEmpty() && trimmed.length() <= 20) {
                set.add(trimmed);
            }
        }
        return List.copyOf(set);
    }

    public boolean hasBudget() {
        return budgetMax != null || budgetMin != null;
    }

    /** 「300~500 元」「500 元以内」「500 元以上」三种说法，给前端和推荐理由复用 */
    public String budgetText() {
        if (budgetMin != null && budgetMax != null) {
            return plain(budgetMin) + " ~ " + plain(budgetMax) + " 元";
        }
        if (budgetMax != null) {
            return plain(budgetMax) + " 元以内";
        }
        if (budgetMin != null) {
            return plain(budgetMin) + " 元以上";
        }
        return "";
    }

    /** 有没有解析出任何可用信息：全空说明客户只是打了个招呼，别硬推 */
    public boolean isEmpty() {
        return category.isBlank() && keywords.isEmpty() && requirements.isEmpty() && scene.isBlank();
    }

    /** 检索用的一句话：品类 + 需求 + 场景词，比原话短，去掉了「我想买」「帮忙看看」这类噪声 */
    public String toQuery() {
        StringBuilder sb = new StringBuilder();
        if (!scene.isBlank()) {
            sb.append(scene).append(' ');
        }
        if (!category.isBlank()) {
            sb.append(category).append(' ');
        }
        // 品类词经常同时出现在 keywords 里（「耳机」「降噪耳机」），拼两遍会把向量往品类上拉偏
        keywords.stream().filter(k -> !k.equals(category)).forEach(k -> sb.append(k).append(' '));
        requirements.stream().filter(r -> !r.equals(category)).forEach(r -> sb.append(r).append(' '));
        String query = sb.toString().trim();
        return query.isEmpty() ? category : query;
    }

    /** 放宽第一档：去掉排除项、预算上限抬高，保留品类与核心需求 */
    public NeedProfile relaxBudget(BigDecimal raise) {
        BigDecimal cap = budgetMax == null ? null
                : budgetMax.add(raise == null ? BigDecimal.ZERO : raise);
        return new NeedProfile(category, keywords, requirements, List.of(), budgetMin, cap, scene, source);
    }

    /** 放宽第二档：只按「品类 + 关键词」找，价格与属性都不再硬卡 */
    public NeedProfile onlyCategory() {
        return new NeedProfile(category, keywords, List.of(), List.of(), null, null, scene, source);
    }

    /** 给前端展示的一句话摘要 */
    public String summary() {
        List<String> parts = new ArrayList<>();
        if (!category.isBlank()) {
            parts.add("品类：" + category);
        }
        if (!keywords.isEmpty()) {
            parts.add("关注：" + String.join("、", keywords));
        }
        if (!requirements.isEmpty()) {
            parts.add("要求：" + String.join("、", requirements));
        }
        if (hasBudget()) {
            parts.add("预算：" + budgetText());
        }
        if (!excludes.isEmpty()) {
            parts.add("排除：" + String.join("、", excludes));
        }
        if (!scene.isBlank()) {
            parts.add("场景：" + scene);
        }
        return String.join(" · ", parts);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
