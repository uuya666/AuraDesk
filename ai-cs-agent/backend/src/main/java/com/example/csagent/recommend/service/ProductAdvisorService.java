package com.example.csagent.recommend.service;

import com.example.csagent.recommend.dto.ProductNeedRequest;
import com.example.csagent.recommend.vo.AdvisorStatusVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;

/**
 * 商品推荐智能体：自然语言需求 → 结构化画像 → 向量召回 → 约束打分 → 推荐列表。
 */
public interface ProductAdvisorService {

    /**
     * 推荐。任何可预期的失败（模型超时、向量库不可用、没有匹配）都会转成
     * 带 {@code status / notice} 的正常响应，不向上抛异常。
     */
    ProductRecommendVO recommend(ProductNeedRequest request);

    /** 自检：向量库是否就绪、索引了多少条、用的什么模型 */
    AdvisorStatusVO status();
}
