package com.example.csagent.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 对话请求
 *
 * @param conversationId 会话ID，也是记忆的 key。首次对话可不传，后端会创建并返回；
 *                       后续带上同一个值即可延续上下文（记忆落库，重启服务不丢）。
 *                       传了不存在的 ID，或该会话不属于这个客户，返回 404
 * @param customerId     客户ID，Agent 靠它定位「这个客户有哪些订单」
 * @param message        用户问题
 * @param intent         对话类型：{@code chat}（默认，走大模型）或 {@code advisor}（导购轮次，
 *                       直接调商品推荐 / 购买方案，不经过大模型）
 * @param productId      仅导购轮次使用：带上它表示「就这件商品给我一份购买方案」，
 *                       不带则按 message 做商品推荐
 */
public record ChatRequest(

        @Size(max = 64, message = "conversationId 长度不能超过 64")
        String conversationId,

        @NotNull(message = "customerId 不能为空")
        Long customerId,

        @NotBlank(message = "message 不能为空")
        @Size(max = 2000, message = "message 长度不能超过 2000 个字符")
        String message,

        @Pattern(regexp = "chat|advisor", message = "intent 只能是 chat 或 advisor")
        String intent,

        Long productId
) {

    public ChatRequest {
        intent = (intent == null || intent.isBlank()) ? "chat" : intent;
    }

    /** 是否导购轮次：是则跳过模型，直接走商品推荐 / 购买方案 */
    public boolean advisor() {
        return "advisor".equals(intent);
    }
}
