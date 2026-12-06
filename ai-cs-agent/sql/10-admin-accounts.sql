-- ============================================================
-- 管理员账户
--
-- 背景：账户菜单下要区分三类账号——客户（customer，唯一能登录的）、
-- 客服账户（cs_staff，被派单 / 工作台身份）、管理员账户（后台权限名单）。
-- 管理员与客服的字段完全一样，没必要再开一张表，用 cs_staff.role=ADMIN 区分：
--   * 客服页固定 role=STAFF，只读写 AGENT / LEAD；
--   * 管理员页固定 role=ADMIN，只读写管理员；
--   * 指派下拉、客服统计、工作台「当前客服」都会排除 ADMIN。
--
-- 说明：
--   * 管理员不接工单，所以不会出现在指派下拉里；
--   * 与客服账户一致，目前不参与系统登录（登录仍是 customer 表）；
--   * INSERT IGNORE，重复执行不会因为工号/姓名已存在而中断。
-- ============================================================

-- 角色注释补上 ADMIN，方便直接看表结构时知道取值
ALTER TABLE `cs_staff`
    MODIFY COLUMN `role` VARCHAR(20) NOT NULL DEFAULT 'AGENT' COMMENT '角色：AGENT 客服 / LEAD 组长 / ADMIN 管理员';

-- 种子管理员：让「管理员账户」页第一次打开就有内容，工号用 AD- 前缀与客服区分
INSERT IGNORE INTO `cs_staff` (`staff_no`, `name`, `phone`, `role`, `enabled`, `remark`)
VALUES ('AD-1001', 'Admin', NULL, 'ADMIN', 1, '系统内置管理员，负责账户与权限');
