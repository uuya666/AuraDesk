package com.example.csagent.product.controller;

import com.example.csagent.common.R;
import com.example.csagent.product.dto.CategorySaveRequest;
import com.example.csagent.product.service.ProductCategoryService;
import com.example.csagent.product.vo.CategoryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 商品分类接口：列表返回先序平铺结果，节点带 depth / pathName / childrenCount 供前端渲染树。
 */
@Tag(name = "08. 商品分类", description = "多级分类：查询/新增/修改/删除")
@RestController
@RequestMapping("/api/product-categories")
public class ProductCategoryController {

    private final ProductCategoryService productCategoryService;

    public ProductCategoryController(ProductCategoryService productCategoryService) {
        this.productCategoryService = productCategoryService;
    }

    @Operation(summary = "分类列表", description = "先序平铺，带 depth / pathName / childrenCount；支持名称搜索与启用状态筛选")
    @GetMapping
    public R<List<CategoryVO>> list(@RequestParam(name = "keyword", required = false) String keyword,
                                    @RequestParam(name = "enabled", required = false) Integer enabled) {
        return R.ok(productCategoryService.list(keyword, enabled));
    }

    @Operation(summary = "分类详情", description = "不存在返回 404")
    @GetMapping("/{id}")
    public R<CategoryVO> detail(@PathVariable("id") Long id) {
        return R.ok(productCategoryService.detail(id));
    }

    @Operation(summary = "新增分类", description = "parentId 为空或 0 表示一级分类；层级不限，同一上级下不允许重名")
    @PostMapping
    public R<CategoryVO> create(@Valid @RequestBody CategorySaveRequest request) {
        return R.ok(productCategoryService.create(request));
    }

    @Operation(summary = "修改分类", description = "可以挂到任意层级，但不能挂到自己或自己的子分类下（409）")
    @PutMapping("/{id}")
    public R<CategoryVO> update(@PathVariable("id") Long id,
                                @Valid @RequestBody CategorySaveRequest request) {
        return R.ok(productCategoryService.update(id, request));
    }

    @Operation(summary = "删除分类", description = "下面还有子分类或商品时返回 409")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable("id") Long id) {
        productCategoryService.delete(id);
        return R.ok();
    }
}
