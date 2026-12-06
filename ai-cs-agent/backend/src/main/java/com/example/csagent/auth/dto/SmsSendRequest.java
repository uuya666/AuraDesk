package com.example.csagent.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 发送手机短信验证码。
 *
 * @param phone 大陆手机号
 * @param scene {@code REGISTER} 注册 / {@code LOGIN} 登录
 */
public record SmsSendRequest(
        @NotBlank(message = "请输入手机号")
        @Pattern(regexp = "^1[3-9]\\d{9}$",
                message = "手机号需为 11 位、以 1 开头、第二位为 3~9 的大陆号码")
        String phone,

        @NotBlank(message = "请指定验证码场景")
        String scene
) {
}
