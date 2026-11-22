package com.example.csagent.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 商品分类新增 / 修改。
 *
 * @param name     分类名称（必填），同一上级下不能重名
 * @param parentId 上级分类ID；不传或传 0 表示一级分类，层级不限（但不能成环）
 * @param sortNo   排序号，不传默认 0，越小越靠前
 * @param enabled  1 启用 / 0 停用，不传默认 1
 */
public record CategorySaveRequest(

        @NotBlank(message = "name 不能为空")
        @Size(max = 50, message = "name 长度不能超过 50 个字符")
        String name,

        Long parentId,

        Integer sortNo,

        Integer enabled
) {
}
