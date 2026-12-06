package com.example.csagent.ai.vo;

import java.util.List;

public record AiProviderVO(
        String id,
        String label,
        String defaultBaseUrl,
        String docsUrl,
        String defaultModel,
        List<String> suggestedModels
) {
}
