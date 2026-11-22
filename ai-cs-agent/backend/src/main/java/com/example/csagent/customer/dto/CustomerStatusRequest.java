package com.example.csagent.customer.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 用户启停用入参。
 *
 * @param enabled 1 启用 / 0 停用
 */
public record CustomerStatusRequest(

        @NotNull(message = "enabled 不能为空")
        @Min(value = 0, message = "enabled 只能是 0 或 1")
        @Max(value = 1, message = "enabled 只能是 0 或 1")
        Integer enabled
) {
}
