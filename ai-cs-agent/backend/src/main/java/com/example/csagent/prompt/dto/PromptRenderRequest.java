package com.example.csagent.prompt.dto;

import java.util.Map;

/**
 * 试渲染请求：把变量填进模板，返回可粘贴的正文。
 *
 * @param vars 变量名 → 值；没传的必填变量会在返回的 missing 里列出
 */
public record PromptRenderRequest(Map<String, String> vars) {
}
