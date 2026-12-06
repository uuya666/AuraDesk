-- ============================================================
-- 客服账户 + 工单指派到人
--
-- 背景：原来 ticket.assignee 只是一个自由文本姓名，谁都能填「小林」，
-- 既不能保证是同一个人，也无法按客服汇总「我手上还有几张工单」。
-- 这里单独建一张 cs_staff（客服账户），工单用 assignee_id 指过去，
-- 同时保留 assignee 姓名快照：客服离职停用后，历史工单仍显示当时是谁处理的。
--
-- 说明：
--   * 客服账户只用于「指派 + 工作台身份 + 工作量统计」，不参与登录；
--     系统登录仍是 customer 表（客户/演示账号），两者不要混用；
--   * name 唯一：下拉框展示成「客服-小林」，重名就分不清是谁；
--   * 停用（enabled=0）的客服不再出现在指派下拉里，但历史工单不受影响；
--   * 只做增量变更，反复执行前请先确认列不存在（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS）。
-- ============================================================

CREATE TABLE IF NOT EXISTS `cs_staff`
(
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `staff_no`   VARCHAR(20)  NOT NULL COMMENT '工号，形如 CS-1001；新增时留空由后端生成',
    `name`       VARCHAR(50)  NOT NULL COMMENT '姓名，下拉与工单里展示为「客服-小林」',
    `phone`      VARCHAR(20)           DEFAULT NULL COMMENT '手机号（选填）',
    `role`       VARCHAR(20)  NOT NULL DEFAULT 'AGENT' COMMENT '角色：AGENT 客服 / LEAD 组长',
    `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1 在岗 / 0 停用',
    `remark`     VARCHAR(255)          DEFAULT NULL COMMENT '备注：擅长领域、班次等',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_staff_no` (`staff_no`),
    UNIQUE KEY `uk_staff_name` (`name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='客服账户';

-- 工单指向客服账户；手工填写的处理人（老数据）assignee_id 为空
ALTER TABLE `ticket`
    ADD COLUMN `assignee_id` BIGINT DEFAULT NULL COMMENT '处理人ID（cs_staff.id），未指派或手工填写时为空' AFTER `assignee`,
    ADD KEY `idx_ticket_assignee` (`assignee_id`);

-- 种子客服：演示「指派给谁」与工作台的「当前客服」
-- 用 INSERT IGNORE，重复执行不会因为工号/姓名已存在而中断
INSERT IGNORE INTO `cs_staff` (`staff_no`, `name`, `phone`, `role`, `enabled`, `remark`)
VALUES ('CS-1001', '小林', '13800001001', 'AGENT', 1, '售后与物流，早班'),
       ('CS-1002', '小周', '13800001002', 'AGENT', 1, '退款审核，中班'),
       ('CS-1003', '阿哲', '13800001003', 'LEAD', 1, '值班组长，处理升级投诉');

-- 历史工单回填：老数据的处理人是「客服-小林」这样的文本，名字能对上就补上 assignee_id，
-- 让这些工单也出现在对应客服的工作台里；对不上的（如「小李」）保持为空，不影响展示。
UPDATE `ticket` t
    JOIN `cs_staff` s
    ON t.`assignee` IN (s.`name`, CONCAT('客服-', s.`name`))
SET t.`assignee_id` = s.`id`
WHERE t.`assignee_id` IS NULL;
