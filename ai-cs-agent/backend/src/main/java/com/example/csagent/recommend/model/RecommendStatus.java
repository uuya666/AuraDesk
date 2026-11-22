package com.example.csagent.recommend.model;

/**
 * 推荐结果状态。前端据此决定横幅颜色与按钮文案，不用解析文案字符串。
 */
public enum RecommendStatus {

    /** 严格条件下命中：预算、排除项、属性都满足 */
    OK,

    /** 严格条件无果，放宽（预算上浮 / 去掉排除项 / 只按品类）后命中 */
    RELAXED,

    /** 放宽后仍无匹配：返回同类兜底商品，并给出改写建议 */
    EMPTY,

    /** 向量库不可用，已降级为数据库关键词检索 */
    DEGRADED,

    /** 解析与检索都失败：明确告知不可用，不编商品 */
    FAILED
}
