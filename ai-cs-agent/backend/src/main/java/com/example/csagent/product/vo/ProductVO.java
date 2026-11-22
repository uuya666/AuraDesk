package com.example.csagent.product.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品出参。
 *
 * <p>带上 categoryName / categoryPath 是为了让列表页一次渲染完，
 * 不用前端自己拿 categoryId 去分类数组里 find（列表页没有这个数组）。
 * 分类是多级的，categoryName 只是叶子名称，categoryPath 才是「厨房电器 / 咖啡机 / 全自动咖啡机」。
 */
public record ProductVO(
        Long id,
        String productNo,
        String name,
        Long categoryId,
        String categoryName,
        String categoryPath,
        BigDecimal price,
        Integer stock,
        String unit,
        String status,
        String description,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
