-- ============================================================
-- 操作日志（客服操作监控）
--
-- 背景：工单转派、客户资料修改、知识库增删这些动作以前只在控制台里留一行日志，
-- 重启即丢，事后问「这张单谁改的状态」查不出来。这里单独落一张表，
-- 回答四个问题：谁、在什么时候、对什么做了什么、结果如何（以及耗时）。
--
-- 说明：
--   * 只做增量变更：CREATE TABLE IF NOT EXISTS，可重复执行；
--   * module / action 存字典编码，翻译见 Dicts.OP_LOG_MODULE / Dicts.OP_LOG_ACTION，
--     前端通过 GET /api/dicts 取中文，和工单状态等既有字典保持同一套机制；
--   * operator_* 是「登录账号」快照：当前登录体系仍然是 customer 表
--     （cs_staff 客服账户只用于指派与工作量统计，不参与登录），
--     所以这里记的是操作时使用的账号，不是被指派的客服；
--     姓名/等级用快照，改名或停用后历史日志不失真；
--   * detail 是请求参数摘要（JSON，超长截断到 500），用于回溯「改了什么」；
--   * 日志只增不改不删：接口不提供删除/清空，审计记录不应该被业务端抹掉；
--   * 不做分区和外键，演示量级（万级）单表足够，靠 idx_created_at 走时间范围。
-- ============================================================

CREATE TABLE IF NOT EXISTS `operation_log`
(
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `operator_id`   BIGINT                DEFAULT NULL COMMENT '操作人ID（customer.id），无会话时为空',
    `operator_name` VARCHAR(50)           DEFAULT NULL COMMENT '操作人姓名快照',
    `operator_level` VARCHAR(20)          DEFAULT NULL COMMENT '操作人等级快照：NORMAL 普通 / VIP 会员',
    `module`        VARCHAR(30)  NOT NULL COMMENT '模块编码：TICKET / CUSTOMER / STAFF / KNOWLEDGE / FEEDBACK',
    `action`        VARCHAR(30)  NOT NULL COMMENT '动作编码：CREATE / UPDATE / DELETE / ASSIGN / STATUS / HANDLE',
    `detail`        VARCHAR(500)          DEFAULT NULL COMMENT '请求参数摘要（JSON，截断 500 字）',
    `uri`           VARCHAR(200)          DEFAULT NULL COMMENT '请求路径，如 /api/tickets/12/assign',
    `http_method`   VARCHAR(10)           DEFAULT NULL COMMENT 'HTTP 方法',
    `ip`            VARCHAR(64)           DEFAULT NULL COMMENT '来源 IP（优先 X-Forwarded-For 首段）',
    `user_agent`    VARCHAR(255)          DEFAULT NULL COMMENT '浏览器 UA（截断），排查「谁用什么端操作的」',
    `success`       TINYINT      NOT NULL DEFAULT 1 COMMENT '结果：1 成功 / 0 失败',
    `error_msg`     VARCHAR(255)          DEFAULT NULL COMMENT '失败原因（业务异常的 message）',
    `cost_ms`       INT                   DEFAULT NULL COMMENT '耗时（毫秒），慢操作排查用',
    `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (`id`),
    KEY `idx_created_at` (`created_at`),
    KEY `idx_operator` (`operator_id`),
    KEY `idx_module_action` (`module`, `action`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='操作日志（客服操作监控）';
