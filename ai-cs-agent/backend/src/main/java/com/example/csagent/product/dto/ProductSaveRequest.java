package com.example.csagent.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 商品新增 / 修改。商品编号由后端生成，不接受前端传入。
 *
 * @param name        商品名称（必填），≤ 120 字符
 * @param categoryId  所属分类（必填），分类必须存在且启用
 * @param price       售价（必填），两位小数，不能为负
 * @param stock       库存（必填），不能为负
 * @param unit        计量单位，不传默认「件」
 * @param status      ON_SALE 在售 / OFF_SHELF 已下架，不传默认 ON_SALE
 * @param description 商品描述，≤ 500 字符
 */
public record ProductSaveRequest(

        @NotBlank(message = "name 不能为空")
        @Size(max = 120, message = "name 长度不能超过 120 个字符")
        String name,

        @NotNull(message = "categoryId 不能为空")
        Long categoryId,

        @NotNull(message = "price 不能为空")
        @DecimalMin(value = "0.00", message = "price 不能为负数")
        @Digits(integer = 8, fraction = 2, message = "price 整数位最多 8 位、小数位最多 2 位")
        BigDecimal price,

        @NotNull(message = "stock 不能为空")
        @Min(value = 0, message = "stock 不能为负数")
        Integer stock,

        @Size(max = 10, message = "unit 长度不能超过 10 个字符")
        String unit,

        String status,

        @Size(max = 500, message = "description 长度不能超过 500 个字符")
        String description
) {
}
