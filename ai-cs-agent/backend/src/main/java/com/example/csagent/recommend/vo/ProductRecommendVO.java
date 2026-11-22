package com.example.csagent.recommend.vo;

import java.util.List;

/**
 * 智能导购出参。
 *
 * <p>无论成功、无匹配还是服务不可用，HTTP 都是 200、{@code code} 都是 200：
 * 「没找到合适的商品」是正常业务结果，不是错误。前端靠 {@code status} 区分，
 * 若这里抛 5xx，页面上只会剩一个红色报错，客户连改写建议都看不到。
 *
 * @param status      见 {@code RecommendStatus}
 * @param notice      面向客户的一句话说明（无匹配/降级时必填）
 * @param suggestions 改写建议，如「试试放宽预算到 600 元」「去掉『静音』这个要求」
 * @param stages      执行轨迹，运营排查用
 */
public record ProductRecommendVO(
        String query,
        NeedProfileVO need,
        List<ProductMatchVO> items,
        int total,
        String status,
        String notice,
        List<String> suggestions,
        boolean degraded,
        List<RecommendStageVO> stages,
        long costMs
) {
}
