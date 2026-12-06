package com.example.csagent.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登录请求：支持手机号或自定义账号两种方式。
 *
 * @param account   手机号或登录账号，取决于 loginType
 * @param password  明文口令，仅用于本次校验，不落库
 * @param captcha   图形验证码（与会话里下发的一致，不区分大小写）
 * @param loginType 登录方式：{@code PHONE} 手机号 / {@code ACCOUNT} 账号；
 *                  不传则按内容自动判断（11 位合规手机号走手机号，其余走账号），
 *                  兼容不传该字段的老调用方
 */
public record LoginRequest(
        @NotBlank(message = "请输入手机号或账号") String account,
        @NotBlank(message = "请输入密码") String password,
        @NotBlank(message = "请输入验证码") String captcha,
        String loginType
) {
}
