package com.example.csagent.recommend.support;

import com.example.csagent.product.service.ProductVectorService;
import com.example.csagent.recommend.model.NeedProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 匹配打分：把「向量相似度」与「约束满足度」合成一个可解释的匹配度。
 *
 * <p>为什么不直接拿余弦值当匹配度：真实 embedding 的余弦在 0.3~0.8 之间浮动，
 * 直接乘 100 显示成「67% 匹配」，客户看不出好坏也不可信；而且它完全不看预算——
 * 客户说「500 以内」，1299 的咖啡机语义再接近也不该排第一。
 *
 * <p>所以拆成两层：
 * <pre>
 * 语义分  semantic   = clamp((cos - floor) / (ceil - floor), 0, 1)   // 线性拉到 0~1
 * 约束分  constraint = 预算 / 品类 / 硬要求 / 关键词 的加权平均（只算客户提过的项）
 * 匹配度  match      = 0.65 × semantic + 0.35 × constraint
 * </pre>
 * 权重可配。语义占大头是因为「客户说人话」时字面经常对不上（「泡脚的」vs「足浴盆」），
 * 约束负责纠偏与淘汰。
 */
@Component
public class ProductMatcher {

    /** 打分结果。rejected=true 表示被硬约束淘汰，service 只在严格轮看这个字段 */
    public record Scored(
            ProductVectorService.Hit hit,
            double cosine,
            double semantic,
            double constraint,
            double match,
            boolean rejected,
            String rejectReason,
            List<String> reasons,
            List<String> warnings
    ) {
    }

    /** 品类不匹配的折扣系数：0.6 是实测出来的——低于它，次要配件仍会挤进前三 */
    private static final double CATEGORY_MISS_PENALTY = 0.6;

    private final double scoreFloor;
    private final double scoreCeil;
    private final double semanticWeight;

    public ProductMatcher(@Value("${app.ai.recommend.score-floor:0.30}") double scoreFloor,
                          @Value("${app.ai.recommend.score-ceil:0.80}") double scoreCeil,
                          @Value("${app.ai.recommend.semantic-weight:0.65}") double semanticWeight) {
        this.scoreFloor = scoreFloor;
        // ceil 必须大于 floor，否则下面除法会炸
        this.scoreCeil = Math.max(scoreCeil, scoreFloor + 0.05);
        this.semanticWeight = Math.min(Math.max(semanticWeight, 0.05), 0.95);
    }

    /**
     * 给一条候选打分。
     *
     * @param strict 严格轮：超预算、命中排除项、下架/无库存直接淘汰；
     *               放宽轮只扣分不淘汰，保证「放宽后一定有东西可看」
     */
    public Scored score(ProductVectorService.Hit hit, NeedProfile need, boolean strict) {
        String text = (safe(hit.name()) + " " + safe(hit.description()) + " " + safe(hit.category()))
                .toLowerCase(Locale.ROOT);
        List<String> reasons = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (strict) {
            String reject = hardReject(hit, text, need);
            if (reject != null) {
                return new Scored(hit, hit.score(), 0, 0, 0, true, reject, List.of(), List.of());
            }
        }

        double semantic = clamp((hit.score() - scoreFloor) / (scoreCeil - scoreFloor));

        // ---- 约束分项：key 是说明，value[0]=得分 value[1]=权重 ----
        List<double[]> parts = new ArrayList<>();

        BigDecimal price = parseMoney(hit.price());
        if (price != null && need.hasBudget()) {
            double budgetScore = 1.0;
            BigDecimal max = need.budgetMax();
            if (max != null && price.compareTo(max) > 0) {
                double over = price.subtract(max).doubleValue() / Math.max(max.doubleValue(), 1);
                if (over <= 0.15) {
                    // 超一点点：可以是运费/配件差异，不淘汰但明显扣分
                    budgetScore = 1.0 - (over / 0.15) * 0.5;
                    warnings.add("超出预算 " + Math.round(over * 100) + "%");
                } else if (strict) {
                    budgetScore = 0.0;
                } else {
                    budgetScore = 0.0;
                    warnings.add("高出预算 " + Math.round(over * 100) + "%");
                }
            }
            BigDecimal min = need.budgetMin();
            if (min != null && price.compareTo(min) < 0) {
                budgetScore = Math.min(budgetScore, 0.75);
                warnings.add("低于预算下限，配置可能偏低");
            }
            parts.add(new double[]{budgetScore, 0.35});
            if (budgetScore >= 0.99) {
                reasons.add("售价 " + moneyText(price) + "，在您 " + need.budgetText() + " 的预算内");
            }
        }

        boolean categoryMissed = false;
        if (!need.category().isBlank()) {
            String category = safe(hit.category()).toLowerCase(Locale.ROOT);
            String name = safe(hit.name()).toLowerCase(Locale.ROOT);
            String cat = need.category().toLowerCase(Locale.ROOT);
            boolean hitCategory = category.contains(cat) || name.contains(cat) || text.contains(cat);
            categoryMissed = !hitCategory;
            parts.add(new double[]{hitCategory ? 1.0 : 0.35, 0.25});
            if (hitCategory) {
                reasons.add("属于「" + safe(hit.category()) + "」，正是您要找的" + need.category());
            }
        }

        if (!need.requirements().isEmpty()) {
            int hitCount = 0;
            for (String requirement : need.requirements()) {
                if (text.contains(requirement.toLowerCase(Locale.ROOT))) {
                    hitCount++;
                } else {
                    warnings.add("描述中未明确说明「" + requirement + "」，建议下单前确认");
                }
            }
            parts.add(new double[]{(double) hitCount / need.requirements().size(), 0.30});
            if (hitCount > 0) {
                reasons.add("满足您要求的" + quotedMatches(text, need.requirements()));
            }
        }

        if (!need.keywords().isEmpty()) {
            int hitCount = 0;
            for (String keyword : need.keywords()) {
                if (!keyword.equals(need.category()) && text.contains(keyword.toLowerCase(Locale.ROOT))) {
                    hitCount++;
                }
            }
            int total = Math.max(1, need.keywords().size() - (need.category().isBlank() ? 0 : 1));
            parts.add(new double[]{Math.min(1.0, (double) hitCount / total), 0.10});
        }

        double constraint = 1.0;
        if (!parts.isEmpty()) {
            double weightSum = 0;
            double scoreSum = 0;
            for (double[] part : parts) {
                scoreSum += part[0] * part[1];
                weightSum += part[1];
            }
            constraint = weightSum == 0 ? 1.0 : scoreSum / weightSum;
        }

        double match = semanticWeight * semantic + (1 - semanticWeight) * constraint;

        // 品类明确但商品品类对不上：打六折再排序。
        // 不直接淘汰是因为客户说的词未必等于分类名（「泡脚的」vs「足浴盆」），
        // 语义足够强时仍该保留；但像「咖啡机」配「马克杯」这种，折完就沉到底了。
        if (categoryMissed) {
            match *= CATEGORY_MISS_PENALTY;
        }

        // 库存/稀缺性放进理由，不参与打分（打分只看需求匹配，库存是决策信息）
        int stock = parseInt(hit.stock());
        if (stock >= 10) {
            reasons.add("现货 " + stock + safe(hit.unit()) + "，下单当天可发");
        } else if (stock > 0) {
            reasons.add("仅剩 " + stock + safe(hit.unit()) + "，想买建议尽快");
        }

        if (reasons.isEmpty()) {
            reasons.add("与您的描述语义最接近");
        }

        return new Scored(hit, hit.score(), round(semantic), round(constraint), round(match),
                false, null, List.copyOf(reasons), List.copyOf(warnings));
    }

    /** 硬淘汰：下架、无库存、超预算、命中客户明确排斥的词 */
    private String hardReject(ProductVectorService.Hit hit, String text, NeedProfile need) {
        if (!"ON_SALE".equalsIgnoreCase(safe(hit.status()))) {
            return "已下架";
        }
        if (parseInt(hit.stock()) <= 0) {
            return "无库存";
        }
        // 预算在严格轮是硬约束：超 15% 以上直接淘汰。
        // 只扣分不淘汰的话，「500 预算」会推出 899 的耳机——语义太强，把预算分拉不回来
        BigDecimal price = parseMoney(hit.price());
        BigDecimal max = need.budgetMax();
        if (price != null && max != null && max.signum() > 0) {
            double over = price.subtract(max).doubleValue() / max.doubleValue();
            if (over > 0.15) {
                return "超出预算 " + Math.round(over * 100) + "%";
            }
        }
        for (String exclude : need.excludes()) {
            if (text.contains(exclude.toLowerCase(Locale.ROOT))) {
                return "命中排除项「" + exclude + "」";
            }
        }
        return null;
    }

    /**
     * 核心属性：从描述里切短句，最多 3 条。
     *
     * <p>商品描述本来就是运营按「，」写的卖点串，直接切比让模型总结更稳、更便宜，
     * 也不会出现「AI 编了一条商品不具备的属性」这种事故。
     */
    public static List<String> coreAttributes(ProductVectorService.Hit hit) {
        LinkedHashSet<String> attributes = new LinkedHashSet<>();
        String description = safe(hit.description());
        // 只按句读切：描述里「一键美式/意式」这种斜杠是并列卖点，切开反而读不懂
        for (String piece : description.split("[，,。；;、|]")) {
            String item = piece.trim();
            if (item.isEmpty() || item.startsWith("（暂无")) {
                continue;
            }
            attributes.add(item.length() > 24 ? item.substring(0, 24) + "…" : item);
            if (attributes.size() >= 3) {
                break;
            }
        }
        if (!safe(hit.category()).isBlank()) {
            attributes.add("分类：" + hit.category());
        }
        return List.copyOf(attributes);
    }

    public static String moneyText(BigDecimal value) {
        if (value == null) {
            return "-";
        }
        return "¥" + value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String quotedMatches(String text, List<String> words) {
        List<String> hits = new ArrayList<>();
        for (String word : words) {
            if (text.contains(word.toLowerCase(Locale.ROOT))) {
                hits.add("「" + word + "」");
            }
        }
        return String.join("、", hits);
    }

    public static BigDecimal parseMoney(String value) {
        if (value == null || value.isBlank() || "-".equals(value.trim())) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int parseInt(String value) {
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
