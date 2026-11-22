package com.example.csagent.recommend.support;

import com.example.csagent.recommend.vo.NeedProfileVO;
import com.example.csagent.recommend.vo.ProductMatchVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;

import java.util.List;

/**
 * 把推荐结果写成一句人话，供对话框直接展示（也作为历史消息落库）。
 *
 * <p>为什么不让模型来写：同一份结果，模型每次措辞不同，还可能把「匹配度 86%」说成「九成把握」。
 * 这里按模板拼装，数字与卡片完全一致；富信息（属性、理由、轨迹）交给卡片，
 * 文字只承担「结论 + 下一步」，一条不超过 3 行。
 */
public final class AdvisorNarrative {

    private AdvisorNarrative() {
    }

    public static String of(ProductRecommendVO vo) {
        if (vo == null) {
            return "这次没拿到推荐结果，换个说法再试一次？";
        }
        List<ProductMatchVO> items = vo.items() == null ? List.of() : vo.items();
        String summary = summaryOf(vo);

        return switch (vo.status() == null ? "" : vo.status()) {
            case "OK", "RELAXED" -> items.isEmpty()
                    ? emptySentence(vo, summary)
                    : hitSentence(vo, items, summary);
            case "EMPTY" -> emptySentence(vo, summary);
            case "DEGRADED" -> items.isEmpty()
                    ? "语义检索暂时不可用，也没能在在售商品里按关键词找到合适的。稍后再试，或者直接告诉我品类和预算。"
                    : "语义检索暂时不可用，先按关键词挑出 " + vo.total() + " 件："
                        + topLine(items.get(0)) + "。需要我核对第一件的库存吗？";
            case "FAILED" -> {
                String notice = blankToNull(vo.notice());
                yield notice != null ? notice : "导购服务暂时不可用，稍后再试；也可以直接说品类和预算，我帮你查。";
            }
            default -> hitSentence(vo, items, summary);
        };
    }

    /** 命中：一句结论 + 最匹配那件的关键信息 + 下一步 */
    private static String hitSentence(ProductRecommendVO vo, List<ProductMatchVO> items, String summary) {
        ProductMatchVO top = items.get(0);
        StringBuilder sb = new StringBuilder();
        if ("RELAXED".equals(vo.status())) {
            sb.append("严格条件下没有完全匹配，放宽后找到 ").append(items.size()).append(" 件，");
            sb.append("其中「").append(top.name()).append("」最接近");
        } else {
            sb.append("按「").append(summary).append("」找到 ").append(items.size()).append(" 件，");
            sb.append("最合适的是「").append(top.name()).append("」");
        }
        sb.append("（").append(top.priceText() == null ? "价格待确认" : top.priceText())
                .append("，匹配度 ").append(top.matchPercent()).append("%）");
        String reason = firstReason(top);
        if (reason != null) {
            sb.append("，").append(reason);
        }
        sb.append("。");
        if (items.size() > 1) {
            sb.append("其他 ").append(items.size() - 1).append(" 件在下面，可以对比着看。");
        }
        sb.append("要核对第一件的库存和合计数吗？");
        return sb.toString();
    }

    /** 无匹配：说清楚为什么 + 给出可以怎么改，不让客户停在死路上 */
    private static String emptySentence(ProductRecommendVO vo, String summary) {
        StringBuilder sb = new StringBuilder();
        String notice = blankToNull(vo.notice());
        sb.append(notice != null ? notice : "没有找到符合「" + summary + "」的商品。");
        List<String> suggestions = vo.suggestions() == null ? List.of() : vo.suggestions();
        if (!suggestions.isEmpty()) {
            sb.append("可以试试：");
            sb.append(String.join("；", suggestions.stream().limit(3).toList()));
            sb.append("。");
        }
        return sb.toString();
    }

    private static String topLine(ProductMatchVO item) {
        return "「" + item.name() + "」" + (item.priceText() == null ? "" : item.priceText())
                + "，匹配度 " + item.matchPercent() + "%";
    }

    /** 理由里常带句末标点，拼进长句会变成「……，续航 30 小时。。」 */
    private static String firstReason(ProductMatchVO item) {
        if (item.reasons() == null || item.reasons().isEmpty()) {
            return null;
        }
        String reason = item.reasons().get(0);
        if (reason == null || reason.isBlank()) {
            return null;
        }
        return reason.replaceAll("[。；;，,、\\s]+$", "");
    }

    private static String summaryOf(ProductRecommendVO vo) {
        NeedProfileVO need = vo.need();
        if (need != null && blankToNull(need.summary()) != null) {
            return need.summary();
        }
        return blankToNull(vo.query()) == null ? "你的需求" : vo.query();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
