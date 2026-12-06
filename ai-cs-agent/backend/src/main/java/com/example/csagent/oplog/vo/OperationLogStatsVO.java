package com.example.csagent.oplog.vo;

/**
 * 日志看板卡片：总量 / 今日 / 失败 / 今日操作人数。
 *
 * @param total     全部记录数
 * @param today     今日记录数
 * @param failed    全部失败记录数（失败率高说明接口在报错，值得点进列表看原因）
 * @param operators 今日操作人数（去重）
 */
public record OperationLogStatsVO(long total, long today, long failed, long operators) {
}
