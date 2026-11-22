package com.example.csagent.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 知识库新增 / 修改
 *
 * @param title    标题（必填）
 * @param category 分类（必填）：AFTER_SALE / LOGISTICS / INVOICE / MEMBER / PRODUCT
 * @param content  正文（必填），会被 AI 检索后作为上下文
 * @param keywords 关键词，逗号分隔，可空
 * @param enabled  是否启用，1 启用 / 0 停用；不传默认 1
 */
public record KnowledgeSaveRequest(

        @NotBlank(message = "title 不能为空")
        @Size(max = 120, message = "title 长度不能超过 120 个字符")
        String title,

        @NotBlank(message = "category 不能为空")
        String category,

        @NotBlank(message = "content 不能为空")
        String content,

        @Size(max = 255, message = "keywords 长度不能超过 255 个字符")
        String keywords,

        Integer enabled
) {
}
