package com.example.csagent.agent.routing;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 一条路由规则：什么特征 → 交给哪个 Agent。
 *
 * <p>匹配方式三种，可组合：
 * <ul>
 *   <li>关键词：原文包含任一词即算命中（中文不用分词，短句场景够用）；</li>
 *   <li>正则：需要「单号 SO\d+」「日期 20\d{2}-\d{2}」这类结构时用；</li>
 *   <li>优先级：多条同时命中取分最高，同分取声明顺序靠前的。</li>
 * </ul>
 *
 * <p>打分 = priority + 命中关键词数 × 5 + 正则命中 10。
 * 关键词命中越多越可信，但优先级仍是主导——运营想让「售货报表」压过泛泛的「推荐」时，
 * 直接把 priority 调高即可，不需要改词表。
 *
 * @param id          规则唯一 id，便于运行时增删
 * @param targetAgent 目标 Agent 的 descriptor.id
 * @param priority    基础分，越大越优先；建议 10~100
 * @param enabled     停用后仍保留配置，只是不参与路由
 * @param keywords    关键词（任一命中即可）
 * @param regex       正则（可空），命中额外加分
 */
public record RoutingRule(
        String id,
        String name,
        String targetAgent,
        int priority,
        boolean enabled,
        List<String> keywords,
        String regex,
        String description
) {

    public RoutingRule {
        keywords = keywords == null ? List.of()
                : keywords.stream().filter(k -> k != null && !k.isBlank()).map(String::trim).toList();
        regex = regex == null || regex.isBlank() ? null : regex;
    }

    public static RoutingRule keyword(String id, String name, String targetAgent, int priority,
                                      String description, String... keywords) {
        return new RoutingRule(id, name, targetAgent, priority, true, List.of(keywords), null, description);
    }

    public boolean matches(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String keyword : keywords) {
            if (lower.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return matchesRegex(text);
    }

    public boolean matchesRegex(String text) {
        if (regex == null) {
            return false;
        }
        try {
            return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text).find();
        } catch (RuntimeException e) {
            // 规则写错了不该拖垮整条路由：当这条的正则不成立
            return false;
        }
    }

    /** 命中后的得分；调用前先用 {@link #matches} 过滤 */
    public int score(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String keyword : keywords) {
            if (lower.contains(keyword.toLowerCase(Locale.ROOT))) {
                hits++;
            }
        }
        return priority + hits * 5 + (matchesRegex(text) ? 10 : 0);
    }
}
