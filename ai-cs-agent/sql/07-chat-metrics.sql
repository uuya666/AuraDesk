-- ============================================================
-- 会话指标统计：右侧「REAL-TIME METRICS」面板的「查询」按钮
--
-- 需求：按日期看「工具调用次数 / 每日使用时间 / token 消耗」曲线。
-- 数据源是 chat_message 表，其中 cost_ms 与 prompt/completion/total_tokens
-- 已存在，缺的是「每轮工具调用次数」，所以这里补一列 tool_calls。
--
-- 说明：
--   * tool_calls 由 AgentServiceImpl 在落库时写入（traceStore.get(traceId).size()）；
--   * 老数据没有这一列，补 0 即可，曲线不会因此报错；
--   * 只对已存在的表做增量 ALTER，反复执行安全。
-- ============================================================

ALTER TABLE `chat_message`
    ADD COLUMN `tool_calls` INT NOT NULL DEFAULT 0 COMMENT '本轮工具调用次数' AFTER `trace_id`;
