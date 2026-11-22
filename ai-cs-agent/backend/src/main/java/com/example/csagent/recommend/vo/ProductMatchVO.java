package com.example.csagent.recommend.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一条推荐商品。
 *
 * <p>匹配度给两种形态：{@code matchScore} 是 0~1 的原始值（便于二次计算/排序），
 * {@code matchPercent} 是取整后的百分数（前端直接显示，避免各页面各写一遍四舍五入）。
 *
 * @param attributes 核心属性：从商品描述里切出来的短句 + 分类 + 价格库存
 * @param reasons    推荐理由，按「命中了哪条需求」逐条给，空数组表示只有语义相近
 * @param warnings   风险提示：客户提了但商品没覆盖的要求，比如「未提到静音」
 */
public record ProductMatchVO(
        int rank,
        Long productId,
        String productNo,
        String name,
        String category,
        BigDecimal price,
        String priceText,
        Integer stock,
        String unit,
        String status,
        List<String> attributes,
        List<String> reasons,
        List<String> warnings,
        double matchScore,
        int matchPercent,
        double semanticScore,
        double constraintScore,
        boolean fallback
) {
}
