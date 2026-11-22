package com.example.csagent.customer.vo;

/**
 * 用户页顶部的统计卡。
 *
 * @param total    用户总数
 * @param vip      VIP 会员
 * @param normal   普通客户
 * @param disabled 已停用
 */
public record CustomerStatsVO(
        long total,
        long vip,
        long normal,
        long disabled
) {
}
