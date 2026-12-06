package com.example.csagent.staff.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 客服启停用请求。
 *
 * @param enabled 1 在岗 / 0 停用
 */
public record StaffStatusRequest(
        @NotNull(message = "enabled 不能为空")
        Integer enabled
) {
}
