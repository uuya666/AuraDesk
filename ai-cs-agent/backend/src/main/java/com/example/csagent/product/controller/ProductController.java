package com.example.csagent.product.controller;

import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.product.dto.ProductSaveRequest;
import com.example.csagent.product.dto.ProductStatusRequest;
import com.example.csagent.product.service.ProductService;
import com.example.csagent.product.service.ProductVectorService;
import com.example.csagent.product.vo.ProductVO;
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

/** 商品管理接口：维护价格、库存与上下架，不涉及交易流程。 */
@Tag(name = "07. 商品", description = "商品分页/详情/增删改、上下架")
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;
    private final ProductVectorService productVectorService;

    public ProductController(ProductService productService, ProductVectorService productVectorService) {
        this.productService = productService;
        this.productVectorService = productVectorService;
    }

    @Operation(summary = "商品分页列表", description = "支持分类、状态、关键词（商品名/编号）筛选，按更新时间倒序")
    @GetMapping
    public R<PageResult<ProductVO>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "categoryId", required = false) Long categoryId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "keyword", required = false) String keyword) {
        return R.ok(productService.page(pageNum, pageSize, categoryId, status, keyword));
    }

    @Operation(summary = "商品语义检索（向量库）",
            description = "在 PostgreSQL 的 pgvector 里按语义召回商品，返回条目式结果：商品id / 分类 / 名称 / 描述 / 参考价 / 相似度")
    @GetMapping("/vector-search")
    public R<List<ProductVectorService.Hit>> vectorSearch(
            @RequestParam("q") String q,
            @RequestParam(name = "topK", defaultValue = "3") int topK) {
        return R.ok(productVectorService.search(q, topK));
    }

    @Operation(summary = "商品详情", description = "不存在返回 404")
    @GetMapping("/{id}")
    public R<ProductVO> detail(@PathVariable("id") Long id) {
        return R.ok(productService.detail(id));
    }

    @Operation(summary = "新增商品", description = "商品编号后端生成；分类必须存在且启用")
    @PostMapping
    public R<ProductVO> create(@Valid @RequestBody ProductSaveRequest request) {
        return R.ok(productService.create(request));
    }

    @Operation(summary = "修改商品", description = "改价不影响历史订单（明细里存的是下单时快照）")
    @PutMapping("/{id}")
    public R<ProductVO> update(@PathVariable("id") Long id,
                               @Valid @RequestBody ProductSaveRequest request) {
        return R.ok(productService.update(id, request));
    }

    @Operation(summary = "上架 / 下架", description = "ON_SALE 上架（分类停用则 409）/ OFF_SHELF 下架")
    @PutMapping("/{id}/status")
    public R<ProductVO> updateStatus(@PathVariable("id") Long id,
                                     @Valid @RequestBody ProductStatusRequest request) {
        return R.ok(productService.updateStatus(id, request.status()));
    }

    @Operation(summary = "删除商品", description = "被订单明细引用时返回 409，请改为下架")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable("id") Long id) {
        productService.delete(id);
        return R.ok();
    }
}
