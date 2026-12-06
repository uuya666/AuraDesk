package com.example.csagent.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 注册请求：注册即建一个客户档案，手机号是必填联系方式，账号可另设一个用于登录。
 *
 * <p>口令只以散列落库（见 {@link com.example.csagent.common.security.PasswordHash}），
 * 登记完成直接建会话，用户不用再登录一次。
 *
 * @param phone           手机号，11 位大陆号码，全表唯一
 * @param account         登录账号（选填），字母开头 4~20 位；留空则系统自动生成一个唯一账号
 * @param password        明文口令，6~32 位
 * @param confirmPassword 二次确认，仅用于一致性校验，不落库
 * @param smsCode         手机短信验证码（先调 {@code /api/auth/sms/send} scene=REGISTER）
 */
public record RegisterRequest(

        @NotBlank(message = "请输入手机号")
        @Pattern(regexp = "^1[3-9]\\d{9}$",
                message = "手机号需为 11 位、以 1 开头、第二位为 3~9 的大陆号码")
        String phone,

        @Pattern(regexp = "^$|^[A-Za-z][A-Za-z0-9_]{3,19}$",
                message = "账号需为 4~20 位，字母开头，只能是字母、数字或下划线")
        String account,

        @NotBlank(message = "请输入密码")
        @Size(min = 6, max = 32, message = "密码长度需为 6~32 位")
        String password,

        @NotBlank(message = "请再次输入密码")
        String confirmPassword,

        @NotBlank(message = "请输入短信验证码")
        @Size(min = 4, max = 8, message = "短信验证码长度不正确")
        String smsCode
) {
}
