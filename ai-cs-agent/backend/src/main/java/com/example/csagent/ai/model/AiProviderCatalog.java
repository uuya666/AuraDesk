package com.example.csagent.ai.model;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * OpenAI 兼容供应商清单：前端下拉与默认 base-url / 模型。
 */
public enum AiProviderCatalog {

    DEEPSEEK("deepseek", "DeepSeek",
            "https://api.deepseek.com",
            "https://api-docs.deepseek.com/",
            "deepseek-chat",
            List.of("deepseek-chat", "deepseek-reasoner")),

    DASHSCOPE("dashscope", "阿里云百炼 / 通义千问",
            "https://dashscope.aliyuncs.com/compatible-mode/v1",
            "https://help.aliyun.com/zh/model-studio/developer-reference/compatibility-of-openai-with-dashscope",
            "qwen-plus",
            List.of("qwen-plus", "qwen-turbo", "qwen-max", "qwen-long")),

    TENCENT("tencent", "腾讯云 Token Plan / 通用 Token Plan（个人版）",
            "https://api.lkeap.cloud.tencent.com/v1",
            "https://cloud.tencent.com/document/product/1772",
            "deepseek-v3",
            List.of("deepseek-v3", "deepseek-r1", "hunyuan-lite")),

    OPENAI("openai", "OpenAI",
            "https://api.openai.com",
            "https://platform.openai.com/docs",
            "gpt-4o-mini",
            List.of("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "o4-mini")),

    CUSTOM("custom", "自定义 OpenAI 兼容",
            "",
            "",
            "Auto",
            List.of());

    private final String id;
    private final String label;
    private final String defaultBaseUrl;
    private final String docsUrl;
    private final String defaultModel;
    private final List<String> suggestedModels;

    AiProviderCatalog(String id, String label, String defaultBaseUrl, String docsUrl,
                      String defaultModel, List<String> suggestedModels) {
        this.id = id;
        this.label = label;
        this.defaultBaseUrl = defaultBaseUrl;
        this.docsUrl = docsUrl;
        this.defaultModel = defaultModel;
        this.suggestedModels = suggestedModels;
    }

    public String id() { return id; }
    public String label() { return label; }
    public String defaultBaseUrl() { return defaultBaseUrl; }
    public String docsUrl() { return docsUrl; }
    public String defaultModel() { return defaultModel; }
    public List<String> suggestedModels() { return suggestedModels; }

    public static Optional<AiProviderCatalog> of(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return Arrays.stream(values()).filter(p -> p.id.equalsIgnoreCase(id.trim())).findFirst();
    }

    public static List<AiProviderCatalog> all() {
        return List.of(values());
    }

    /** Auto / 空 → 供应商默认模型；自定义且仍是 Auto 则原样返回，由调用方校验。 */
    public String resolveModel(String modelName) {
        if (modelName == null || modelName.isBlank() || "Auto".equalsIgnoreCase(modelName.trim())) {
            return defaultModel;
        }
        return modelName.trim();
    }
}
