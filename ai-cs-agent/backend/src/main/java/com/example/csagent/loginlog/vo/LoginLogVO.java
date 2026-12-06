package com.example.csagent.loginlog.vo;

import java.time.LocalDateTime;

/**
 * 登录日志展示对象。
 *
 * <p>失败记录里 customerName 可能为空（输入值查无此人），前端直接落到「未匹配账号」。
 */
public record LoginLogVO(
        Long id,
        String account,
        Long customerId,
        String customerName,
        String customerLevel,
        String loginType,
        String action,
        Integer success,
        String reasonCode,
        String reason,
        String ip,
        String userAgent,
        Integer costMs,
        LocalDateTime createdAt
) {
}
