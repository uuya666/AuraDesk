package com.example.csagent.product.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 商品上下架入参。
 *
 * @param status ON_SALE 上架 / OFF_SHELF 下架；上架时要求所属分类处于启用状态
 */
public record ProductStatusRequest(

        @NotBlank(message = "status 不能为空")
        String status
) {
}
