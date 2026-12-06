-- 意见反馈
CREATE TABLE IF NOT EXISTS `feedback`
(
    `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `customer_id`   BIGINT        NOT NULL COMMENT '提交人',
    `customer_name` VARCHAR(50)   NOT NULL COMMENT '提交人姓名快照',
    `title`         VARCHAR(120)  NOT NULL COMMENT '标题',
    `content`       TEXT          NOT NULL COMMENT '内容',
    `images`        TEXT                   DEFAULT NULL COMMENT '图片 URL JSON 数组',
    `status`        VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / PROCESSING / RESOLVED / CLOSED',
    `reply`         VARCHAR(2000)          DEFAULT NULL COMMENT '处理回复',
    `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_feedback_customer` (`customer_id`),
    KEY `idx_feedback_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='意见反馈';
