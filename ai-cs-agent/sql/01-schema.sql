-- =====================================================================
--  AuraDesk 智能客服工作台 —— 数据库结构
--  MySQL 8.0+   执行顺序：01-schema.sql -> 02-data.sql
--  说明：所有时间字段由数据库自动维护，Java 侧只读不写，降低样板代码
-- =====================================================================

CREATE DATABASE IF NOT EXISTS `cs_agent`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `cs_agent`;

-- 先删后建，方便反复练习；生产环境请勿这样写
-- 顺序：子表在前、父表在后（order_item 引用 orders / product，product 引用 product_category）
DROP TABLE IF EXISTS `ticket`;
DROP TABLE IF EXISTS `chat_message`;
DROP TABLE IF EXISTS `conversation`;
DROP TABLE IF EXISTS `knowledge_article`;
DROP TABLE IF EXISTS `order_item`;
DROP TABLE IF EXISTS `product`;
DROP TABLE IF EXISTS `product_category`;
DROP TABLE IF EXISTS `orders`;
DROP TABLE IF EXISTS `customer`;

-- ---------------------------------------------------------------------
-- 1. 客户表
-- ---------------------------------------------------------------------
CREATE TABLE `customer`
(
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`       VARCHAR(50)  NOT NULL COMMENT '客户姓名',
    `phone`      VARCHAR(20)  NOT NULL COMMENT '手机号（演示数据，非真实），11 位大陆手机号',
    `account`    VARCHAR(50)           DEFAULT NULL COMMENT '登录账号（选填）：字母开头 4~20 位字母/数字/下划线，与手机号二选一登录',
    `avatar`     VARCHAR(255)          DEFAULT NULL COMMENT '头像 URL（阿里云 OSS 直链或本地 /uploads/...），为空时前端显示姓氏首字',
    `level`      VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT '客户等级：NORMAL 普通 / VIP 会员',
    `remark`     VARCHAR(255)          DEFAULT NULL COMMENT '备注',
    `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1 启用 / 0 停用',
    `password`   VARCHAR(120) NOT NULL DEFAULT '' COMMENT '口令散列：salt$sha256(salt+明文)，不存明文',
    `last_login_at` DATETIME              DEFAULT NULL COMMENT '最近一次登录时间',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_customer_phone` (`phone`),
    UNIQUE KEY `uk_customer_account` (`account`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='客户';

-- ---------------------------------------------------------------------
-- 2. 订单表（含物流信息，客服最常查询的数据）
--    注意：表名用 orders，因为 order 是 SQL 保留字
-- ---------------------------------------------------------------------
CREATE TABLE `orders`
(
    `id`                BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `order_no`          VARCHAR(32)    NOT NULL COMMENT '订单号',
    `customer_id`       BIGINT         NOT NULL COMMENT '客户ID',
    `product_name`      VARCHAR(120)   NOT NULL COMMENT '商品名称',
    `amount`            DECIMAL(10, 2) NOT NULL COMMENT '订单金额',
    `status`            VARCHAR(20)    NOT NULL COMMENT '订单状态：PAID 已付款 / SHIPPED 已发货 / DELIVERED 已签收 / COMPLETED 已完成 / REFUNDING 退款中',
    `pay_time`          DATETIME                DEFAULT NULL COMMENT '支付时间',
    `logistics_company` VARCHAR(50)             DEFAULT NULL COMMENT '快递公司',
    `tracking_no`       VARCHAR(50)             DEFAULT NULL COMMENT '运单号',
    `logistics_status`  VARCHAR(20)             DEFAULT NULL COMMENT '物流状态：PENDING 待发货 / IN_TRANSIT 运输中 / DELIVERED 已签收 / RETURNING 退回中',
    `logistics_info`    VARCHAR(255)            DEFAULT NULL COMMENT '最新物流轨迹描述',
    `created_at`        DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_orders_no` (`order_no`),
    KEY `idx_orders_customer` (`customer_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='订单';

-- ---------------------------------------------------------------------
-- 3. 知识库文章（AI 回答业务规则的唯一事实来源）
-- ---------------------------------------------------------------------
CREATE TABLE `knowledge_article`
(
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `title`      VARCHAR(120) NOT NULL COMMENT '标题',
    `category`   VARCHAR(30)  NOT NULL COMMENT '分类：AFTER_SALE 售后 / LOGISTICS 物流 / INVOICE 发票 / MEMBER 会员 / PRODUCT 产品',
    `content`    TEXT         NOT NULL COMMENT '正文（AI 检索后作为上下文注入）',
    `keywords`   VARCHAR(255)          DEFAULT NULL COMMENT '关键词，逗号分隔，用于简单检索',
    `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用 / 0 停用',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_knowledge_category` (`category`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='知识库文章';

-- ---------------------------------------------------------------------
-- 4. 会话表（一个 conversationId = 一段 AI 记忆窗口）
-- ---------------------------------------------------------------------
CREATE TABLE `conversation`
(
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `conversation_id` VARCHAR(64)  NOT NULL COMMENT '会话业务ID（前端生成或后端生成，用于 ChatMemory 关联）',
    `customer_id`     BIGINT       NOT NULL COMMENT '客户ID',
    `title`           VARCHAR(120) NOT NULL DEFAULT '新会话' COMMENT '会话标题（取首条用户消息前 30 字）',
    `status`          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '会话状态：ACTIVE / CLOSED',
    `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_conversation_biz_id` (`conversation_id`),
    KEY `idx_conversation_customer` (`customer_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='会话';

-- ---------------------------------------------------------------------
-- 5. 会话消息（落库用于历史回放，AI 记忆由 ChatMemory 单独维护）
-- ---------------------------------------------------------------------
CREATE TABLE `chat_message`
(
    `id`              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `conversation_id` VARCHAR(64) NOT NULL COMMENT '会话业务ID',
    `role`            VARCHAR(20) NOT NULL COMMENT '角色：user / assistant',
    `content`         TEXT        NOT NULL COMMENT '消息内容',
    `trace_id`        VARCHAR(64)          DEFAULT NULL COMMENT '本轮 AI 调用的链路ID',
    `tool_calls`      INT         NOT NULL DEFAULT 0 COMMENT '本轮工具调用次数',
    `cost_ms`         INT                  DEFAULT NULL COMMENT '本轮耗时（毫秒）',
    `prompt_tokens`   INT                  DEFAULT NULL COMMENT '本轮 Prompt 消耗的 token（模型未返回时为空）',
    `completion_tokens` INT                DEFAULT NULL COMMENT '本轮回答消耗的 token',
    `total_tokens`    INT                  DEFAULT NULL COMMENT '本轮总 token 数',
    `created_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_message_conversation` (`conversation_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='会话消息';

-- ---------------------------------------------------------------------
-- 6. 工单表（AI 解决不了时自动创建，转人工处理）
-- ---------------------------------------------------------------------
CREATE TABLE `ticket`
(
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ticket_no`       VARCHAR(32)  NOT NULL COMMENT '工单号',
    `conversation_id` VARCHAR(64)           DEFAULT NULL COMMENT '来源会话ID，手工建单可为空',
    `customer_id`     BIGINT       NOT NULL COMMENT '客户ID',
    `customer_name`   VARCHAR(50)  NOT NULL COMMENT '客户姓名（冗余字段，列表展示免关联）',
    `title`           VARCHAR(120) NOT NULL COMMENT '工单标题',
    `content`         TEXT         NOT NULL COMMENT '问题描述',
    `category`        VARCHAR(30)  NOT NULL DEFAULT 'OTHER' COMMENT '分类：ORDER / LOGISTICS / REFUND / PRODUCT / OTHER',
    `priority`        VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM' COMMENT '优先级：LOW / MEDIUM / HIGH / URGENT',
    `status`          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING 待处理 / PROCESSING 处理中 / RESOLVED 已解决 / CLOSED 已关闭',
    `ai_summary`      VARCHAR(500)          DEFAULT NULL COMMENT 'AI 生成的摘要',
    `assignee`        VARCHAR(50)           DEFAULT NULL COMMENT '处理人',
    `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `closed_at`       DATETIME              DEFAULT NULL COMMENT '关闭时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ticket_no` (`ticket_no`),
    KEY `idx_ticket_status` (`status`),
    KEY `idx_ticket_customer` (`customer_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='工单';

-- ---------------------------------------------------------------------
-- 7. Spring AI 会话记忆表（第 6 阶段作业 1：把记忆落到数据库）
--    这张表由 Spring AI 的 JDBC 记忆 starter 在启动时自动创建
--    （见 application.yml 的 initialize-schema: always），这里列出来只是让你知道它长什么样。
--
--    与业务表 chat_message 的区别：
--      chat_message     给「人」看——前端渲染聊天记录、按 traceId 追溯每条消息
--      SPRING_AI_CHAT_MEMORY  给「模型」看——按 conversation_id 取最近 N 条，拼进下一次 Prompt
--    两者内容有重叠，但职责不同，不要互相替代。
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `SPRING_AI_CHAT_MEMORY`
(
    `conversation_id` VARCHAR(36) NOT NULL,
    `content`         TEXT        NOT NULL,
    `type`            ENUM ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL') NOT NULL,
    `timestamp`       TIMESTAMP   NOT NULL,
    INDEX `SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_TIMESTAMP_IDX` (`conversation_id`, `timestamp`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='Spring AI 会话记忆（框架自动维护）';

-- ---------------------------------------------------------------------
-- 8. 商品分类（固定两层：parent_id = 0 为一级，> 0 指向某个一级分类）
--
--    唯一键 (parent_id, name) 一举两得：
--      ① 同级不允许重名；
--      ② 最左前缀就是 parent_id，查「某父分类下的子分类」能直接走索引，
--         不需要再单独建 idx_parent。
-- ---------------------------------------------------------------------
CREATE TABLE `product_category`
(
    `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`       VARCHAR(50) NOT NULL COMMENT '分类名称',
    `parent_id`  BIGINT      NOT NULL DEFAULT 0 COMMENT '上级分类ID：0 表示一级分类',
    `sort_no`    INT         NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `enabled`    TINYINT     NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用 / 0 停用',
    `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_category_parent_name` (`parent_id`, `name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='商品分类';

-- ---------------------------------------------------------------------
-- 9. 商品（订单明细通过 product_id 引用；名称与价格在明细里另存快照）
--
--    为什么没有 is_deleted：被订单明细引用的商品不允许删除，只能下架，
--    这样历史订单永远能追溯到商品来历，也就不需要逻辑删除。
-- ---------------------------------------------------------------------
CREATE TABLE `product`
(
    `id`          BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `product_no`  VARCHAR(32)    NOT NULL COMMENT '商品编号，形如 SP20261101001',
    `name`        VARCHAR(120)   NOT NULL COMMENT '商品名称',
    `category_id` BIGINT         NOT NULL COMMENT '所属分类ID（product_category.id）',
    `price`       DECIMAL(10, 2) NOT NULL COMMENT '售价（元）',
    `stock`       INT            NOT NULL DEFAULT 0 COMMENT '库存',
    `unit`        VARCHAR(10)    NOT NULL DEFAULT '件' COMMENT '计量单位：件 / 台 / 只 / 副',
    `status`      VARCHAR(20)    NOT NULL DEFAULT 'ON_SALE' COMMENT '状态：ON_SALE 在售 / OFF_SHELF 已下架',
    `description` VARCHAR(500)            DEFAULT NULL COMMENT '商品描述',
    `created_at`  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_product_no` (`product_no`),
    KEY `idx_product_category` (`category_id`),
    KEY `idx_product_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='商品';

-- ---------------------------------------------------------------------
-- 10. 订单明细（一单多件）
--
--     与 orders 表的分工：
--       orders.product_name / amount  订单摘要与实付金额（权威值，列表与 AI 工具都读它）
--       order_item                    逐行明细（商品、单价、数量、小计）
--     price / subtotal 都是「下单那一刻」的快照，商品后面改价改名都不会影响历史订单。
--
--     唯一键 (order_id, product_id)：
--       ① 覆盖「按订单查明细」，不用再建 idx_order_id；
--       ② 同一单里同一商品只能出现一行，多件用 quantity 表达。
-- ---------------------------------------------------------------------
CREATE TABLE `order_item`
(
    `id`           BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `order_id`     BIGINT         NOT NULL COMMENT '订单ID（orders.id）',
    `product_id`   BIGINT         NOT NULL COMMENT '商品ID（product.id）',
    `product_name` VARCHAR(120)   NOT NULL COMMENT '商品名称（快照，商品改名不影响历史订单）',
    `price`        DECIMAL(10, 2) NOT NULL COMMENT '下单时单价（快照）',
    `quantity`     INT            NOT NULL DEFAULT 1 COMMENT '数量',
    `subtotal`     DECIMAL(10, 2) NOT NULL COMMENT '行小计 = price × quantity',
    `created_at`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_item_order_product` (`order_id`, `product_id`),
    KEY `idx_item_product` (`product_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='订单明细';
