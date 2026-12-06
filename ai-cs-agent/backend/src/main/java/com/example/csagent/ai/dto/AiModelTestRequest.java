package com.example.csagent.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 测试连接：不落库，用当前表单参数打一枪。 */
public record AiModelTestRequest(

        @NotBlank(message = "请选择供应商")
        @Size(max = 40)
        String providerId,

        @Size(max = 255)
        String baseUrl,

        @NotBlank(message = "请填写 API Key")
        @Size(max = 512)
        String apiKey,

        @Size(max = 100)
        String modelName
) {
}
