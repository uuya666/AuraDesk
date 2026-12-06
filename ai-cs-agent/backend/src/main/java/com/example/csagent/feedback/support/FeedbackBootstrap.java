package com.example.csagent.feedback.support;

import com.example.csagent.config.DataSourceRoutes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

@Component
@Order(41)
public class FeedbackBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FeedbackBootstrap.class);

    private static final String DDL = """
            CREATE TABLE IF NOT EXISTS `feedback`
            (
                `id`            BIGINT        NOT NULL AUTO_INCREMENT,
                `customer_id`   BIGINT        NOT NULL,
                `customer_name` VARCHAR(50)   NOT NULL,
                `title`         VARCHAR(120)  NOT NULL,
                `content`       TEXT          NOT NULL,
                `images`        TEXT                   DEFAULT NULL,
                `status`        VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
                `reply`         VARCHAR(2000)          DEFAULT NULL,
                `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
                `updated_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                PRIMARY KEY (`id`),
                KEY `idx_feedback_customer` (`customer_id`),
                KEY `idx_feedback_status` (`status`)
            ) ENGINE = InnoDB
              DEFAULT CHARSET = utf8mb4
            """;

    private final DataSource dataSource;

    public FeedbackBootstrap(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            new JdbcTemplate(DataSourceRoutes.named(dataSource, DataSourceRoutes.MYSQL)).execute(DDL);
            log.info("已确保 feedback 表存在");
        } catch (Exception e) {
            log.warn("创建 feedback 失败（可手工执行 sql/13-feedback.sql）：{}", e.getMessage());
        }
    }
}
