package com.example.csagent.product.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.product.dto.ProductSaveRequest;
import com.example.csagent.product.vo.ProductVO;

/**
 * 商品主数据服务：分页、详情、增删改、上下架。
 *
 * <p>被订单明细引用的商品只能下架不能删除；上架要求分类启用；商品编号由后端生成。
 */
public interface ProductService {

    /** 分页查询；categoryId 会连带整棵子树，keyword 同时匹配名称与编号 */
    PageResult<ProductVO> page(int pageNum, int pageSize, Long categoryId, String status, String keyword);

    ProductVO detail(Long id);

    ProductVO create(ProductSaveRequest request);

    ProductVO update(Long id, ProductSaveRequest request);

    ProductVO updateStatus(Long id, String status);

    void delete(Long id);
}
