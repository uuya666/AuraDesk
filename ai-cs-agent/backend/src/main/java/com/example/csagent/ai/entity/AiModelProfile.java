package com.example.csagent.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 后台配置的 OpenAI 兼容模型档案。 */
@Data
@TableName("ai_model_profile")
public class AiModelProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String providerId;

    private String baseUrl;

    private String apiKey;

    /** 模型名；Auto 表示用供应商默认 */
    private String modelName;

    /** 1=当前启用 */
    private Integer active;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
