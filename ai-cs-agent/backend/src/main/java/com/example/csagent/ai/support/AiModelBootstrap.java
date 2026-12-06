package com.example.csagent.ai.support;

import com.example.csagent.ai.service.AiModelService;
import com.example.csagent.config.DataSourceRoutes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * 确保 ai_model_profile 表存在，并在有启用配置时热切换 ChatClient。
 */
@Component
@Order(40)
public class AiModelBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AiModelBootstrap.class);

    private static final String DDL = """
            CREATE TABLE IF NOT EXISTS `ai_model_profile`
            (
                `id`          BIGINT        NOT NULL AUTO_INCREMENT,
                `name`        VARCHAR(100)  NOT NULL,
                `provider_id` VARCHAR(40)   NOT NULL,
                `base_url`    VARCHAR(255)  NOT NULL,
                `api_key`     VARCHAR(512)  NOT NULL,
                `model_name`  VARCHAR(100)  NOT NULL DEFAULT 'Auto',
                `active`      TINYINT       NOT NULL DEFAULT 0,
                `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
                `updated_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                PRIMARY KEY (`id`),
                KEY `idx_ai_model_active` (`active`)
            ) ENGINE = InnoDB
              DEFAULT CHARSET = utf8mb4
            """;

    private final DataSource dataSource;
    private final AiModelService aiModelService;

    public AiModelBootstrap(DataSource dataSource, AiModelService aiModelService) {
        this.dataSource = dataSource;
        this.aiModelService = aiModelService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            DataSource mysql = DataSourceRoutes.named(dataSource, DataSourceRoutes.MYSQL);
            new JdbcTemplate(mysql).execute(DDL);
            log.info("已确保 ai_model_profile 表存在");
        } catch (Exception e) {
            log.warn("创建 ai_model_profile 失败（可手工执行 sql/12-ai-model-profile.sql）：{}", e.getMessage());
        }
        aiModelService.applyActiveOnStartup();
    }
}
