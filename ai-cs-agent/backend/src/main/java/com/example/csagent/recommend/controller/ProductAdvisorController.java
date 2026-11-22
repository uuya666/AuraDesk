package com.example.csagent.recommend.controller;

import com.example.csagent.common.R;
import com.example.csagent.recommend.dto.ProductNeedRequest;
import com.example.csagent.recommend.service.ProductAdvisorService;
import com.example.csagent.recommend.vo.AdvisorStatusVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 智能导购接口。
 *
 * <p>放在 {@code /api/products/recommend} 而不是新开一个 {@code /api/advisor}：
 * 它检索的对象就是商品，挂在商品域下前面网关按域限流、鉴权都更自然。
 */
@Tag(name = "11. 智能导购", description = "自然语言需求解析、向量召回、匹配度排序与推荐理由；含无匹配/降级处理")
@RestController
@RequestMapping("/api/products")
public class ProductAdvisorController {

    private final ProductAdvisorService productAdvisorService;

    public ProductAdvisorController(ProductAdvisorService productAdvisorService) {
        this.productAdvisorService = productAdvisorService;
    }

    @Operation(summary = "商品智能推荐",
            description = """
                    输入一句自然语言需求，返回按匹配度排序的商品推荐。
                    每件商品包含：名称、核心属性、推荐理由、匹配度（0~100）。
                    无匹配时 status=EMPTY 且返回同类兜底商品；向量/模型不可用时 status=DEGRADED/FAILED，
                    HTTP 仍为 200，具体看 status 与 notice。""")
    @PostMapping("/recommend")
    public R<ProductRecommendVO> recommend(@Valid @RequestBody ProductNeedRequest request) {
        return R.ok(productAdvisorService.recommend(request));
    }

    @Operation(summary = "智能导购自检",
            description = "向量索引是否就绪、商品向量条数、embedding 模型与维度；排查「推不出来」先看这里")
    @GetMapping("/recommend/health")
    public R<AdvisorStatusVO> health() {
        return R.ok(productAdvisorService.status());
    }
}
