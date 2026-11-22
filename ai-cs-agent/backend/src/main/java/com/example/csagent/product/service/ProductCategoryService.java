package com.example.csagent.product.service;

import com.example.csagent.product.dto.CategorySaveRequest;
import com.example.csagent.product.entity.ProductCategory;
import com.example.csagent.product.vo.CategoryVO;

import java.util.List;
import java.util.Map;

/**
 * 商品分类服务：多级树的查询与维护。
 *
 * <p>层级不限，parentId=0 表示一级分类；改上级时向上回溯防成环。
 */
public interface ProductCategoryService {

    /** 先序平铺整棵树（带 depth/pathName/childrenCount）；keyword 命中时带出全部祖先 */
    List<CategoryVO> list(String keyword, Integer enabled);

    CategoryVO detail(Long id);

    CategoryVO create(CategorySaveRequest request);

    CategoryVO update(Long id, CategorySaveRequest request);

    /** 有子分类或有商品（含子树）时不允许删除 */
    void delete(Long id);

    /** 取分类实体，不存在抛 404 */
    ProductCategory require(Long id);

    /** 取启用状态的分类，未启用抛 409（商品上架、分类下拉都要用） */
    ProductCategory requireEnabled(Long id);

    /** id -> 名称，列表、详情里补冗余字段用，避免 N+1 */
    Map<Long, String> nameMap();

    /** id -> 完整路径（如「家用电器 / 厨房电器」） */
    Map<Long, String> pathMap();

    /** 自己 + 全部子孙的 id；传 null 返回空列表（表示不过滤） */
    List<Long> selfAndDescendantIds(Long categoryId);
}
