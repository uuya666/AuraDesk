package com.example.csagent.recommend.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 解析出的需求画像（出参）。
 *
 * <p>把模型内部字段暴露给前端，是为了让客户能核对「它到底听懂了什么」：
 * 解析错了，改一句话重说即可，不用猜为什么推的东西不对。
 *
 * @param summary 一句话摘要，前端直接展示
 * @param source  LLM / RULE，RULE 表示模型解析失败已降级
 */
public record NeedProfileVO(
        String category,
        List<String> keywords,
        List<String> requirements,
        List<String> excludes,
        BigDecimal budgetMin,
        BigDecimal budgetMax,
        String budgetText,
        String scene,
        String summary,
        String source
) {
}
