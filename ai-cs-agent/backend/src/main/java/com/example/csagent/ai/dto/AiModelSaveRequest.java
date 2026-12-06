package com.example.csagent.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 更新模型配置。
 *
 * @param name       展示名，可空（空则用供应商名）
 * @param providerId 供应商 id
 * @param baseUrl    自定义时必填；其它供应商可空（用默认）
 * @param apiKey     API Key；更新时传空表示保持原 Key
 * @param modelName  模型名，Auto 或具体名
 * @param activate   保存后是否立即启用
 */
public record AiModelSaveRequest(

        @Size(max = 100)
        String name,

        @NotBlank(message = "请选择供应商")
        @Size(max = 40)
        String providerId,

        @Size(max = 255)
        String baseUrl,

        @Size(max = 512)
        String apiKey,

        @Size(max = 100)
        String modelName,

        Boolean activate
) {
}
