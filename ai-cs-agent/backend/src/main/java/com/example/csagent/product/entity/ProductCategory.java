package com.example.csagent.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品分类，固定两层。
 *
 * <p>parent_id = 0 表示一级分类，大于 0 表示挂在某个一级分类下。
 * 用 0 而不是 NULL 表示"没有上级"，这样 SQL 比较不用处理三值逻辑，
 * 前端也能直接用 parentId &gt; 0 判断层级。
 */
@Data
@TableName("product_category")
public class ProductCategory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 上级分类ID：0 表示一级分类 */
    private Long parentId;

    /** 排序号，越小越靠前 */
    private Integer sortNo;

    /** 1 启用 / 0 停用 */
    private Integer enabled;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
