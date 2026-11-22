package com.example.csagent.ai;

import com.example.csagent.ai.dto.ChatRequest;
import com.example.csagent.ai.vo.ChatAdvisorVO;
import com.example.csagent.recommend.support.AdvisorNarrative;
import com.example.csagent.recommend.vo.NeedProfileVO;
import com.example.csagent.recommend.vo.ProductMatchVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 导购并入对话后的契约测试：请求意图判定、摘要文案、富数据装配。
 *
 * 这三块都是纯函数，不需要 Spring 上下文——它们在「页面被删掉」这件事上最容易出问题，
 * 比如 intent 没默认值导致老前端调不通，或者摘要里写死一套数字、
 * 与卡片上的匹配度对不上。
 */
class ChatAdvisorContractTest {

    /* ---------------- 请求意图 ---------------- */

    @Test
    @DisplayName("不传 intent 默认走普通对话，老调用方不受影响")
    void intentDefaultsToChat() {
        ChatRequest request = new ChatRequest(null, 1L, "我的订单到哪了", null, null);

        assertThat(request.intent()).isEqualTo("chat");
        assertThat(request.advisor()).isFalse();
    }

    @Test
    @DisplayName("空白 intent 也按 chat 处理，不抛 400")
    void blankIntentFallsBackToChat() {
        assertThat(new ChatRequest(null, 1L, "随便问问", "  ", null).intent()).isEqualTo("chat");
    }

    @Test
    @DisplayName("intent=advisor 且带 productId 时进购买方案")
    void advisorWithProductId() {
        ChatRequest request = new ChatRequest("conv-1", 1L, "就这件", "advisor", 88L);

        assertThat(request.advisor()).isTrue();
        assertThat(request.productId()).isEqualTo(88L);
    }

    /* ---------------- 摘要文案 ---------------- */

    @Test
    @DisplayName("命中：摘要里出现商品名与匹配度，且只保留一句")
    void hitNarrative() {
        ProductRecommendVO vo = recommend("OK", "500 元以内的足浴盆", List.of(
                item(1, "恒温足浴盆", "¥399.00", 86, "预算内，比同类低 60 元。")));

        String text = AdvisorNarrative.of(vo);

        assertThat(text).contains("恒温足浴盆").contains("86%").contains("¥399.00");
        // 理由自带句号，拼进长句会出现「。。」，这里必须被剥掉
        assertThat(text).doesNotContain("。。");
    }

    @Test
    @DisplayName("放宽：先说清是放宽后的结果，不能让客户以为严格匹配成功")
    void relaxedNarrative() {
        ProductRecommendVO vo = recommend("RELAXED", "300 元以内的咖啡机", List.of(
                item(1, "小型咖啡机", "¥359.00", 71, "功能匹配")));

        assertThat(AdvisorNarrative.of(vo))
                .startsWith("严格条件下没有完全匹配")
                .contains("放宽后找到 1 件");
    }

    @Test
    @DisplayName("无匹配：给改写建议，不让客户停在死路上")
    void emptyNarrative() {
        ProductRecommendVO vo = new ProductRecommendVO("500 元以内的投影仪", null, List.of(), 0,
                "EMPTY", "没有找到符合「500 元以内的投影仪」的商品。", List.of("把预算放宽到 800 元"), false,
                List.of(), 12L);

        String text = AdvisorNarrative.of(vo);

        assertThat(text).contains("没有找到").contains("把预算放宽到 800 元");
    }

    @Test
    @DisplayName("降级且无结果：明说检索不可用，别装成「没有这个商品」")
    void degradedNarrativeWithoutItems() {
        ProductRecommendVO vo = new ProductRecommendVO("降噪耳机", null, List.of(), 0,
                "DEGRADED", null, List.of(), true, List.of(), 8L);

        assertThat(AdvisorNarrative.of(vo)).contains("语义检索暂时不可用");
    }

    /* ---------------- 富数据装配 ---------------- */

    @Test
    @DisplayName("推荐轮次只填 recommend，购买方案留空，前端据此选卡片")
    void advisorVoForRecommend() {
        ProductRecommendVO vo = recommend("OK", "耳机", List.of(item(1, "降噪耳机", "¥999.00", 88, "预算内")));

        ChatAdvisorVO payload = ChatAdvisorVO.recommend(vo);

        assertThat(payload.mode()).isEqualTo("recommend");
        assertThat(payload.recommend()).isSameAs(vo);
        assertThat(payload.purchase()).isEmpty();
    }

    @Test
    @DisplayName("购买方案为空时不抛 NPE，省得前端拿 null 去读字段")
    void advisorVoForPurchaseToleratesNull() {
        ChatAdvisorVO payload = ChatAdvisorVO.purchase(null);

        assertThat(payload.mode()).isEqualTo("purchase");
        assertThat(payload.recommend()).isNull();
        assertThat(payload.purchase()).isEmpty();
    }

    /* ---------------- 构造辅助 ---------------- */

    private static ProductRecommendVO recommend(String status, String summary, List<ProductMatchVO> items) {
        NeedProfileVO need = new NeedProfileVO("足浴盆", List.of("泡脚"), List.of(), List.of(),
                BigDecimal.ZERO, new BigDecimal("500"), "500 元以内", "送长辈", summary, "LLM");
        return new ProductRecommendVO(summary, need, items, items.size(), status, null,
                List.of(), false, List.of(), 30L);
    }

    private static ProductMatchVO item(int rank, String name, String priceText, int percent, String reason) {
        return new ProductMatchVO(rank, (long) rank, "P00" + rank, name, "足浴盆",
                new BigDecimal("399.00"), priceText, 12, "台", "ON_SALE",
                List.of("恒温 45℃"), List.of(reason), List.of(), percent / 100.0, percent, 0.8, 0.9, false);
    }
}
