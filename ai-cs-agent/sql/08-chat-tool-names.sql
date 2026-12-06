-- ============================================================
-- 会话指标统计：「工具调用」从曲线改成「用了哪些工具」的列表
--
-- 原来 chat_message 只记了每轮工具调用次数（tool_calls），没有方法名，
-- 所以只能画「每天调用了几次」的曲线，答不出「用的是哪几个工具」。
-- 这里补一列 tool_names，落库时把这一轮调过的工具方法名按实际调用顺序
-- 用英文逗号拼起来（例如 searchKnowledge,queryOrder,searchKnowledge）。
--
-- 说明：
--   * 由 AgentServiceImpl 在写 assistant 消息时写入（traceStore.get(traceId) 的方法名）；
--   * 老数据没有这一列，留空即可：列表按「有名字的消息」聚合，老消息不会报错；
--   * 列宽 512 够放约 40 个方法名，单轮工具调用不会超过这个量；
--   * 只做增量 ALTER，反复执行安全。
-- ============================================================

ALTER TABLE `chat_message`
    ADD COLUMN `tool_names` VARCHAR(512) NULL
        COMMENT '本轮调用过的工具方法名（按调用顺序，重复保留，英文逗号分隔）' AFTER `tool_calls`;
