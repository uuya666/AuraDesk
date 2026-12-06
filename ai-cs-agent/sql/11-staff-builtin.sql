-- ============================================================
-- 系统内置账户标记
--
-- 背景：管理员账户里有且只有一个兜底账号（AD-1001 / Admin），
-- 它负责后台的账户与权限，一旦被停用或删除，后台就没人能改账户了。
-- 与其靠「工号别改」这种口头约定，不如在表上标死：
--   * built_in=1 的账户不能停用、不能删除（后端 409 硬拦，前端按钮置灰）；
--   * 改名 / 改备注 / 改手机号仍然允许，方便接手的人署自己的名字。
--
-- 注意：ALTER 不可重复执行，跑过一次就行。
-- ============================================================

ALTER TABLE `cs_staff`
    ADD COLUMN `built_in` TINYINT NOT NULL DEFAULT 0
        COMMENT '1 系统内置账户：不可停用、不可删除' AFTER `enabled`;

-- 把种子管理员标成内置；按工号 + 角色双重条件，避免误伤同号的其他数据
UPDATE `cs_staff`
SET `built_in` = 1
WHERE `staff_no` = 'AD-1001'
  AND `role` = 'ADMIN';

-- 兜底：如果种子行被改过工号，按「唯一的管理员」再认一次
UPDATE `cs_staff`
SET `built_in` = 1
WHERE `role` = 'ADMIN'
  AND `built_in` = 0
  AND (SELECT cnt FROM (SELECT COUNT(*) AS cnt FROM `cs_staff` WHERE `role` = 'ADMIN') t) = 1;
