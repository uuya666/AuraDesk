package com.example.csagent.recommend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 智能导购请求：客户用一句自然语言说想买什么。
 *
 * <p>不做「品类 / 价格 / 属性」三个下拉框，是因为客户真实表达本来就混在一起：
 * 「想给爸妈买个能泡脚的，五百以内，别太大」——让模型去拆，比让人填表自然。
 *
 * @param message 客户原话
 * @param topK    返回几条推荐，默认 3，最多 10
 */
public record ProductNeedRequest(

        @NotBlank(message = "message 不能为空")
        @Size(max = 500, message = "描述请控制在 500 字以内")
        String message,

        @Min(value = 1, message = "topK 至少为 1")
        @Max(value = 10, message = "topK 最多为 10")
        Integer topK
) {
}
