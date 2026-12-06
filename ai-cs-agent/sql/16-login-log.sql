-- ============================================================
-- 登录日志（登录 / 退出审计）
--
-- 背景：操作日志记的是「登录之后做了什么」，登录这一段本身反而查不到：
-- 谁在什么时候从哪里登进来、失败了几次、为什么失败、账号是不是被停用，
-- 现在只能靠控制台日志，重启即丢。这里单独落一张表。
--
-- 说明：
--   * 只做增量变更：CREATE TABLE IF NOT EXISTS，可重复执行；
--   * account 记录「输入值」而不是匹配到的用户：失败时也要能看出
--     有人在用哪个手机号/账号探活，这正是查撞库的线索；
--   * customer_* 是匹配到的用户快照（查无此人时为空），改名/停用后历史不失真；
--   * action 存字典编码：LOGIN / LOGOUT，翻译见 Dicts.LOGIN_ACTION；
--   * reason_code 存失败分类：CAPTCHA / CREDENTIALS / LOCKED / DISABLED / BAD_REQUEST，
--     翻译见 Dicts.LOGIN_FAIL_REASON；reason 保留业务异常原文，便于直接看原因；
--   * 不记 session id、不记口令：前者等于令牌，后者是凭据，落库即泄露；
--   * 只增不改不删：接口不提供写入/删除入口。
-- ============================================================

CREATE TABLE IF NOT EXISTS `login_log`
(
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `account`        VARCHAR(64)          DEFAULT NULL COMMENT '登录时输入的账号/手机号（原样记录，失败也记）',
    `customer_id`    BIGINT               DEFAULT NULL COMMENT '匹配到的用户ID（customer.id），查无此人时为空',
    `customer_name`  VARCHAR(50)          DEFAULT NULL COMMENT '姓名快照',
    `customer_level` VARCHAR(20)          DEFAULT NULL COMMENT '等级快照：NORMAL 普通 / VIP 会员',
    `login_type`     VARCHAR(20)          DEFAULT NULL COMMENT '登录方式：PHONE / ACCOUNT / AUTO',
    `action`         VARCHAR(20)  NOT NULL DEFAULT 'LOGIN' COMMENT '动作编码：LOGIN 登录 / LOGOUT 退出',
    `success`        TINYINT      NOT NULL DEFAULT 1 COMMENT '结果：1 成功 / 0 失败',
    `reason_code`    VARCHAR(30)           DEFAULT NULL COMMENT '失败分类：CAPTCHA / CREDENTIALS / LOCKED / DISABLED / BAD_REQUEST',
    `reason`         VARCHAR(255)          DEFAULT NULL COMMENT '失败原因原文（业务异常 message）',
    `ip`             VARCHAR(64)           DEFAULT NULL COMMENT '来源 IP（优先 X-Forwarded-For 首段）',
    `user_agent`     VARCHAR(255)          DEFAULT NULL COMMENT '浏览器 UA（截断）',
    `cost_ms`        INT                   DEFAULT NULL COMMENT '耗时（毫秒），含验证码校验与口令比对',
    `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (`id`),
    KEY `idx_created_at` (`created_at`),
    KEY `idx_account` (`account`),
    KEY `idx_customer` (`customer_id`),
    KEY `idx_success_action` (`success`, `action`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='登录日志（登录/退出审计）';
