package com.example.csagent.product.vo;

import java.time.LocalDateTime;

/**
 * 商品分类出参。
 *
 * <p>层级不再固定两级，所以除了 parentId 还要把 depth / pathName 一起带出去：
 * 前端渲染缩进和下拉框文案都靠这两个字段，不用自己拿 parentId 逐级回溯。
 *
 * @param parentName    上级分类名，一级分类为 null
 * @param productCount  该分类下直接挂的商品数（含已下架），删除前的占用量提示
 * @param childrenCount 直接子分类数量，前端决定要不要显示展开箭头
 * @param depth         层级，一级分类为 1
 * @param pathName      从根到自己的全路径，例如「厨房电器 / 咖啡机 / 全自动咖啡机」
 */
public record CategoryVO(
        Long id,
        String name,
        Long parentId,
        String parentName,
        Integer sortNo,
        Integer enabled,
        long productCount,
        long childrenCount,
        int depth,
        String pathName,
        LocalDateTime createdAt
) {
}
