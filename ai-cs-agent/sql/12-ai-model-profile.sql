-- ============================================================
-- AI 模型配置（OpenAI 兼容协议）
-- 后台「设置 → 模型」可增删改、测试连接、切换当前启用模型。
-- ============================================================

CREATE TABLE IF NOT EXISTS `ai_model_profile`
(
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`        VARCHAR(100)  NOT NULL COMMENT '展示名，默认取供应商名',
    `provider_id` VARCHAR(40)   NOT NULL COMMENT '供应商：deepseek / dashscope / tencent / openai / custom',
    `base_url`    VARCHAR(255)  NOT NULL COMMENT 'OpenAI 兼容 base-url',
    `api_key`     VARCHAR(512)  NOT NULL COMMENT 'API Key',
    `model_name`  VARCHAR(100)  NOT NULL DEFAULT 'Auto' COMMENT '模型名；Auto 表示用供应商默认',
    `active`      TINYINT       NOT NULL DEFAULT 0 COMMENT '1=当前启用',
    `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_ai_model_active` (`active`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='AI 模型配置';
