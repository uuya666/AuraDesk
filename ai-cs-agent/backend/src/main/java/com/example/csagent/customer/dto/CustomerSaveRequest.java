package com.example.csagent.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 用户新增 / 修改。
 *
 * @param name    姓名（必填），≤ 50 字符
 * @param phone   手机号（必填），11 位大陆手机号，全表唯一
 * @param account 登录账号（选填），字母开头 4~20 位字母/数字/下划线，全表唯一；
 *                留空表示该用户只能用手机号登录
 * @param level   NORMAL 普通 / VIP 会员，不传默认 NORMAL
 * @param remark  备注，≤ 255 字符
 * @param enabled 1 启用 / 0 停用，不传默认启用
 */
public record CustomerSaveRequest(

        @NotBlank(message = "name 不能为空")
        @Size(max = 50, message = "name 长度不能超过 50 个字符")
        String name,

        @NotBlank(message = "phone 不能为空")
        @Pattern(regexp = "^1[3-9]\\d{9}$",
                message = "手机号需为 11 位、以 1 开头、第二位为 3~9 的大陆号码")
        String phone,

        @Pattern(regexp = "^$|^[A-Za-z][A-Za-z0-9_]{3,19}$",
                message = "account 需为 4~20 位，字母开头，只能是字母、数字或下划线")
        String account,

        String level,

        @Size(max = 255, message = "remark 长度不能超过 255 个字符")
        String remark,

        Integer enabled
) {
}
