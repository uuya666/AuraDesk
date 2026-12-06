package com.example.csagent.ai.vo;

public record AiModelProfileVO(
        Long id,
        String name,
        String providerId,
        String providerLabel,
        String baseUrl,
        /** 脱敏后的 Key，形如 sk-****abcd */
        String apiKeyMasked,
        boolean hasApiKey,
        String modelName,
        String resolvedModel,
        boolean active,
        String createdAt,
        String updatedAt
) {
}
