package com.example.csagent.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 工单智能归类请求：把一段口语化的问题描述交给大模型，
 * 输出结构化的「分类 + 优先级 + 标题 + 摘要」。
 *
 * @param content 问题描述
 */
public record AnalyzeRequest(

        @NotBlank(message = "content 不能为空")
        @Size(max = 2000, message = "content 长度不能超过 2000 个字符")
        String content
) {
}
