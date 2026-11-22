package com.example.csagent.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.order.entity.OrderItem;
import com.example.csagent.order.mapper.OrderItemMapper;
import com.example.csagent.product.dto.ProductSaveRequest;
import com.example.csagent.product.entity.Product;
import com.example.csagent.product.entity.ProductCategory;
import com.example.csagent.product.mapper.ProductMapper;
import com.example.csagent.product.service.ProductCategoryService;
import com.example.csagent.product.service.ProductService;
import com.example.csagent.product.service.ProductVectorService;
import com.example.csagent.product.vo.ProductVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** 商品服务实现：编号生成、被订单明细引用时禁止删除、上架前校验分类启用。 */
@Service
public class ProductServiceImpl implements ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductServiceImpl.class);

    private static final DateTimeFormatter PRODUCT_NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String STATUS_ON_SALE = "ON_SALE";
    private static final String STATUS_OFF_SHELF = "OFF_SHELF";
    private static final String DEFAULT_UNIT = "件";

    private final ProductMapper productMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductCategoryService productCategoryService;
    private final ProductVectorService productVectorService;

    public ProductServiceImpl(ProductMapper productMapper,
                              OrderItemMapper orderItemMapper,
                              ProductCategoryService productCategoryService,
                              ProductVectorService productVectorService) {
        this.productMapper = productMapper;
        this.orderItemMapper = orderItemMapper;
        this.productCategoryService = productCategoryService;
        this.productVectorService = productVectorService;
    }

    @Override
    public PageResult<ProductVO> page(int pageNum, int pageSize, Long categoryId, String status, String keyword) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);

        checkStatusIfPresent(status);

        // 选一级分类时要把整棵子树的商品都带出来，否则「厨房电器」永远是 0 条
        List<Long> categoryIds = productCategoryService.selfAndDescendantIds(categoryId);

        LambdaQueryWrapper<Product> wrapper = Wrappers.lambdaQuery(Product.class)
                .in(!categoryIds.isEmpty(), Product::getCategoryId, categoryIds)
                .eq(StringUtils.hasText(status), Product::getStatus, status)
                .orderByDesc(Product::getUpdatedAt)
                .orderByDesc(Product::getId);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Product::getName, kw).or().like(Product::getProductNo, kw));
        }

        IPage<Product> result = productMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        Map<Long, String> categoryNames = productCategoryService.nameMap();
        Map<Long, String> categoryPaths = productCategoryService.pathMap();
        List<ProductVO> list = result.getRecords().stream()
                .map(product -> toVO(product, categoryNames, categoryPaths))
                .toList();
        return PageResult.of(list, result.getTotal(), safePageNum, safePageSize);
    }

    @Override
    public ProductVO detail(Long id) {
        return toVO(require(id), productCategoryService.nameMap(), productCategoryService.pathMap());
    }

    @Override
    public ProductVO create(ProductSaveRequest request) {
        String status = normalizeStatus(request.status());
        ProductCategory category = checkCategory(request.categoryId(), STATUS_ON_SALE.equals(status));

        Product product = new Product();
        product.setProductNo(nextProductNo());
        product.setName(request.name().trim());
        product.setCategoryId(category.getId());
        product.setPrice(request.price());
        product.setStock(request.stock());
        product.setUnit(StringUtils.hasText(request.unit()) ? request.unit().trim() : DEFAULT_UNIT);
        product.setStatus(status);
        product.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        productMapper.insert(product);
        syncVector();
        return detail(product.getId());
    }

    @Override
    public ProductVO update(Long id, ProductSaveRequest request) {
        require(id);
        String status = normalizeStatus(request.status());
        ProductCategory category = checkCategory(request.categoryId(), STATUS_ON_SALE.equals(status));

        Product patch = new Product();
        patch.setId(id);
        patch.setName(request.name().trim());
        patch.setCategoryId(category.getId());
        patch.setPrice(request.price());
        patch.setStock(request.stock());
        patch.setUnit(StringUtils.hasText(request.unit()) ? request.unit().trim() : DEFAULT_UNIT);
        patch.setStatus(status);
        // 描述允许清空，所以传空串时明确写 null（MyBatis-Plus 默认不更新 null，这里用空串表达"清空"）
        patch.setDescription(request.description() == null ? "" : request.description().trim());
        productMapper.updateById(patch);
        syncVector();
        return detail(id);
    }

    @Override
    public ProductVO updateStatus(Long id, String status) {
        Product product = require(id);
        String target = normalizeStatus(status);
        if (STATUS_ON_SALE.equals(target)) {
            productCategoryService.requireEnabled(product.getCategoryId());
        }

        Product patch = new Product();
        patch.setId(id);
        patch.setStatus(target);
        productMapper.updateById(patch);
        syncVector();
        return detail(id);
    }

    @Override
    public void delete(Long id) {
        require(id);
        Long referenced = orderItemMapper.selectCount(
                Wrappers.lambdaQuery(OrderItem.class).eq(OrderItem::getProductId, id));
        if (referenced != null && referenced > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "该商品已被 " + referenced + " 条订单明细引用，不能删除，请改为下架");
        }
        productMapper.deleteById(id);
        syncVector();
    }

    /**
     * 商品资料变了就重建语义副本。
     *
     * <p>向量库只是检索层的一份副本，写失败不能影响商品本身的增删改，
     * 所以这里吞掉异常只告警——下次改动或重启会再补一次。
     */
    private void syncVector() {
        try {
            productVectorService.refresh();
        } catch (Exception e) {
            log.warn("商品向量索引刷新失败，等下次改动或重启再补：{}", e.getMessage());
        }
    }

    private Product require(Long id) {
        Product product = id == null ? null : productMapper.selectById(id);
        if (product == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在: " + id);
        }
        return product;
    }

    /**
     * @param mustBeEnabled 上架状态要求分类启用；已下架的商品允许留在停用分类里（否则没法再编辑它）
     */
    private ProductCategory checkCategory(Long categoryId, boolean mustBeEnabled) {
        return mustBeEnabled
                ? productCategoryService.requireEnabled(categoryId)
                : productCategoryService.require(categoryId);
    }

    private void checkStatusIfPresent(String status) {
        if (StringUtils.hasText(status) && !Dicts.contains(Dicts.PRODUCT_STATUS, status)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的商品状态: " + status);
        }
    }

    private String normalizeStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return STATUS_ON_SALE;
        }
        String value = status.trim().toUpperCase();
        if (!Dicts.contains(Dicts.PRODUCT_STATUS, value)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的商品状态: " + status);
        }
        return value;
    }

    private ProductVO toVO(Product product, Map<Long, String> categoryNames, Map<Long, String> categoryPaths) {
        return new ProductVO(
                product.getId(),
                product.getProductNo(),
                product.getName(),
                product.getCategoryId(),
                categoryNames.get(product.getCategoryId()),
                categoryPaths.get(product.getCategoryId()),
                product.getPrice(),
                product.getStock(),
                product.getUnit(),
                product.getStatus(),
                product.getDescription(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }

    /**
     * 商品编号：SP + 时间戳 + 3 位随机数。
     * 撞号概率极低，但仍先查一次，避免唯一索引抛 500 给前端。
     */
    private String nextProductNo() {
        for (int i = 0; i < 5; i++) {
            String candidate = "SP" + PRODUCT_NO_FORMAT.format(LocalDateTime.now())
                    + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
            Long exists = productMapper.selectCount(
                    Wrappers.lambdaQuery(Product.class).eq(Product::getProductNo, candidate));
            if (exists == null || exists == 0) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.CONFLICT, "商品编号生成失败，请重试");
    }
}
