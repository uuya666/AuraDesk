package com.example.csagent.loginlog.vo;

/**
 * 登录日志统计卡片：总量 / 今日记录 / 今日失败 / 今日登录人数。
 *
 * <p>loginUsers 只算「登录成功且 action=LOGIN」的去重用户数，
 * 不把退出、失败也算成「有人登录」，否则这个数字会虚高。
 */
public record LoginLogStatsVO(
        long total,
        long today,
        long failedToday,
        long loginUsers
) {
}
