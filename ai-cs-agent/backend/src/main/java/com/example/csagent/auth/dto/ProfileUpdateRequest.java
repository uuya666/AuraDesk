package com.example.csagent.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改自己的资料：只允许改姓名与账号。
 *
 * <p>手机号是登录凭据、等级与启用状态由管理员维护，都不在这里开放，
 * 避免用户把自己改到登不进去或越过权限。
 *
 * @param name    姓名，≤ 50 字符
 * @param account 登录账号，可留空（留空后只能用手机号登录），全表唯一
 */
public record ProfileUpdateRequest(

        @NotBlank(message = "请输入姓名")
        @Size(max = 50, message = "姓名长度不能超过 50 个字符")
        String name,

        @Pattern(regexp = "^$|^[A-Za-z][A-Za-z0-9_]{3,19}$",
                message = "账号需为 4~20 位，字母开头，只能是字母、数字或下划线")
        String account
) {
}
