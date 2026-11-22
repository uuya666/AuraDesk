package com.example.csagent.auth.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 登录用户信息：登录成功、刷新页面拉 /api/auth/me 都返回这一份。
 *
 * <p>带上订单数与累计消费，是为了让顶栏的「当前用户」一眼就能看出这个人值多少钱，
 * 不用再点进用户管理页。
 *
 * @param account     登录账号，没设置时为 null（只能用手机号登录）
 * @param avatar      头像 URL，没上传时为 null（前端显示姓氏首字）
 * @param loginAt     本次登录时间，拉 /me 时为 null
 * @param lastLoginAt 上一次登录时间，首次登录为 null
 */
public record LoginUserVO(
        Long id,
        String name,
        String phone,
        String account,
        String avatar,
        String level,
        Integer enabled,
        long orderCount,
        BigDecimal totalAmount,
        LocalDateTime lastLoginAt,
        LocalDateTime loginAt
) {
}
