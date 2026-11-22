package com.example.csagent.ai.vo;

import com.example.csagent.recommend.vo.ProductRecommendVO;

import java.util.Map;

/**
 * 对话里的导购富数据：前端据此渲染商品卡或购买方案。
 *
 * <p>{@code answer} 只放一句人话摘要（也是历史消息里能翻到的内容），
 * 结构化数据放这里——两件事分开，前端才能既保留原文又能画出卡片，
 * 不会出现「卡片上写 86%、气泡里写 90%」这种两套口径。
 *
 * @param mode      recommend（推荐列表）/ purchase（购买方案）
 * @param recommend 推荐结果，mode=recommend 时非空
 * @param purchase  购买方案，mode=purchase 时非空（字段由 product-order 智能体给出）
 */
public record ChatAdvisorVO(
        String mode,
        ProductRecommendVO recommend,
        Map<String, Object> purchase
) {

    public ChatAdvisorVO {
        purchase = purchase == null ? Map.of() : Map.copyOf(purchase);
    }

    public static ChatAdvisorVO recommend(ProductRecommendVO recommend) {
        return new ChatAdvisorVO("recommend", recommend, Map.of());
    }

    public static ChatAdvisorVO purchase(Map<String, Object> plan) {
        return new ChatAdvisorVO("purchase", null, plan);
    }
}
