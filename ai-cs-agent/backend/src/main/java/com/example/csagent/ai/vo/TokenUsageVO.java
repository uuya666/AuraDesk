package com.example.csagent.ai.vo;

import org.springframework.ai.chat.metadata.Usage;

/**
 * 一轮对话的 token 消耗。
 *
 * @param promptTokens     输入（System + 历史 + 本轮问题）消耗
 * @param completionTokens 输出（模型回答）消耗
 * @param totalTokens      合计
 */
public record TokenUsageVO(int promptTokens, int completionTokens, int totalTokens) {

    /**
     * 从框架的 Usage 转换。
     *
     * <p>返回 null 的两种情况：没有 metadata（比如流式没开 stream-usage），
     * 或者模型给的是全 0（部分兼容 OpenAI 协议的网关会这样占位）。
     */
    public static TokenUsageVO from(Usage usage) {
        if (usage == null) {
            return null;
        }
        Integer prompt = usage.getPromptTokens();
        Integer completion = usage.getCompletionTokens();
        Integer total = usage.getTotalTokens();
        int p = prompt == null ? 0 : prompt;
        int c = completion == null ? 0 : completion;
        int t = total == null ? p + c : total;
        if (t <= 0) {
            return null;
        }
        return new TokenUsageVO(p, c, t);
    }
}
