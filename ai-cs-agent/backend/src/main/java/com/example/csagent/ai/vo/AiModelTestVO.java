package com.example.csagent.ai.vo;

import java.util.List;

public record AiModelTestVO(
        boolean ok,
        String message,
        long latencyMs,
        String resolvedModel,
        /** 探测到的模型列表（失败时可能为空） */
        List<String> models
) {
}
