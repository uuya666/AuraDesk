package com.example.csagent.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.product.dto.CategorySaveRequest;
import com.example.csagent.product.entity.Product;
import com.example.csagent.product.entity.ProductCategory;
import com.example.csagent.product.mapper.ProductCategoryMapper;
import com.example.csagent.product.mapper.ProductMapper;
import com.example.csagent.product.service.ProductCategoryService;
import com.example.csagent.product.vo.CategoryVO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 分类服务实现：分类表只有几十条，一次查全量在内存里拼父子，比递归 SQL 简单。
 */
@Service
public class ProductCategoryServiceImpl implements ProductCategoryService {

    /** 一级分类的 parent_id 约定值 */
    private static final long ROOT_PARENT_ID = 0L;

    /** 脏数据兜底：父子指针万一成环，最多回溯这么多次就停，避免死循环 */
    private static final int MAX_WALK = 64;

    private final ProductCategoryMapper productCategoryMapper;
    private final ProductMapper productMapper;

    public ProductCategoryServiceImpl(ProductCategoryMapper productCategoryMapper,
                                      ProductMapper productMapper) {
        this.productCategoryMapper = productCategoryMapper;
        this.productMapper = productMapper;
    }

    /**
     * 分类列表：先序遍历（一级 → 它的所有子孙 → 下一个一级），前端按 depth 缩进、按 childrenCount 决定是否可展开。
     *
     * @param keyword 按名称模糊搜索，可空。命中任意层级时会把它的祖先链路一起带出来，
     *                否则前端拿到的是一堆没有归属的孤儿子分类
     * @param enabled 1 只看启用 / 0 只看停用 / null 全部；带关键字时忽略该条件（搜了就得看得见）
     */
    @Override
    public List<CategoryVO> list(String keyword, Integer enabled) {
        List<ProductCategory> all = productCategoryMapper.selectList(
                Wrappers.lambdaQuery(ProductCategory.class)
                        .orderByAsc(ProductCategory::getSortNo)
                        .orderByAsc(ProductCategory::getId));

        Map<Long, ProductCategory> byId = all.stream()
                .collect(Collectors.toMap(ProductCategory::getId, c -> c, (a, b) -> a, LinkedHashMap::new));
        Map<Long, Long> childCounts = countChildrenGrouped(all);
        Set<Long> visible = resolveVisible(keyword, enabled, all, byId);

        // 按父分组；父不在可见集合里时当根处理（启用状态过滤掉父分类的情况）
        Map<Long, List<ProductCategory>> childrenByParent = new LinkedHashMap<>();
        for (ProductCategory category : all) {
            if (!visible.contains(category.getId())) {
                continue;
            }
            long parentId = parentOf(category);
            long key = parentId != ROOT_PARENT_ID && visible.contains(parentId) ? parentId : ROOT_PARENT_ID;
            childrenByParent.computeIfAbsent(key, k -> new ArrayList<>()).add(category);
        }

        List<CategoryVO> result = new ArrayList<>();
        collect(ROOT_PARENT_ID, childrenByParent, byId, childCounts, result);
        return result;
    }

    @Override
    public CategoryVO detail(Long id) {
        ProductCategory category = require(id);
        List<ProductCategory> all = productCategoryMapper.selectList(Wrappers.lambdaQuery(ProductCategory.class));
        Map<Long, ProductCategory> byId = all.stream()
                .collect(Collectors.toMap(ProductCategory::getId, c -> c, (a, b) -> a, LinkedHashMap::new));
        return toVO(category, byId, countChildren(id));
    }

    @Override
    public CategoryVO create(CategorySaveRequest request) {
        long parentId = normalizeParentId(request.parentId());
        checkParent(parentId, null);
        String name = request.name().trim();
        checkNameUnique(parentId, name, null);

        ProductCategory category = new ProductCategory();
        category.setName(name);
        category.setParentId(parentId);
        category.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
        category.setEnabled(request.enabled() == null ? 1 : request.enabled());

        productCategoryMapper.insert(category);
        return detail(category.getId());
    }

    @Override
    public CategoryVO update(Long id, CategorySaveRequest request) {
        ProductCategory current = require(id);
        long parentId = normalizeParentId(request.parentId());
        checkParent(parentId, id);

        String name = request.name().trim();
        checkNameUnique(parentId, name, id);
        checkEnabledSwitch(id, request.enabled() == null ? current.getEnabled() : request.enabled());

        ProductCategory patch = new ProductCategory();
        patch.setId(id);
        patch.setName(name);
        patch.setParentId(parentId);
        patch.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
        patch.setEnabled(request.enabled() == null ? current.getEnabled() : request.enabled());
        productCategoryMapper.updateById(patch);
        return detail(id);
    }

    @Override
    public void delete(Long id) {
        require(id);

        long children = countChildren(id);
        if (children > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "该分类下还有 " + children + " 个子分类，请先删除子分类");
        }
        long products = countProducts(id, null);
        if (products > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "该分类下还有 " + products + " 个商品，不能删除（可以先把它们移到别的分类）");
        }
        productCategoryMapper.deleteById(id);
    }

    /** 供商品模块校验：分类必须存在 */
    @Override
    public ProductCategory require(Long id) {
        ProductCategory category = id == null ? null : productCategoryMapper.selectById(id);
        if (category == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品分类不存在: " + id);
        }
        return category;
    }

    /** 供商品模块校验：分类必须存在且启用，否则不能挂商品 */
    @Override
    public ProductCategory requireEnabled(Long id) {
        ProductCategory category = require(id);
        if (category.getEnabled() == null || category.getEnabled() != 1) {
            throw new BizException(ErrorCode.CONFLICT, "分类「" + category.getName() + "」已停用，不能挂载商品");
        }
        return category;
    }

    /** id → 名称，商品列表批量补 categoryName 用 */
    @Override
    public Map<Long, String> nameMap() {
        return productCategoryMapper.selectList(Wrappers.lambdaQuery(ProductCategory.class))
                .stream()
                .collect(Collectors.toMap(ProductCategory::getId, ProductCategory::getName, (a, b) -> a));
    }

    /** id → 全路径名称，商品列表补 categoryPath 用 */
    @Override
    public Map<Long, String> pathMap() {
        List<ProductCategory> all = productCategoryMapper.selectList(Wrappers.lambdaQuery(ProductCategory.class));
        Map<Long, ProductCategory> byId = all.stream()
                .collect(Collectors.toMap(ProductCategory::getId, c -> c, (a, b) -> a, LinkedHashMap::new));
        Map<Long, String> result = new LinkedHashMap<>();
        all.forEach(c -> result.put(c.getId(), String.join(" / ", pathOf(c, byId))));
        return result;
    }

    /**
     * 自己和所有子孙的 id，商品按分类筛选时用：
     * 选「厨房电器」应该把「咖啡机 → 全自动咖啡机」下的商品一起筛出来。
     */
    @Override
    public List<Long> selfAndDescendantIds(Long categoryId) {
        if (categoryId == null) {
            return List.of();
        }
        List<ProductCategory> all = productCategoryMapper.selectList(Wrappers.lambdaQuery(ProductCategory.class));
        Map<Long, List<Long>> childrenByParent = new LinkedHashMap<>();
        for (ProductCategory category : all) {
            childrenByParent.computeIfAbsent(parentOf(category), k -> new ArrayList<>()).add(category.getId());
        }
        List<Long> ids = new ArrayList<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(categoryId);
        while (!queue.isEmpty() && ids.size() < MAX_WALK * 16) {
            Long current = queue.poll();
            if (current == null || ids.contains(current)) {
                continue;
            }
            ids.add(current);
            queue.addAll(childrenByParent.getOrDefault(current, List.of()));
        }
        return ids;
    }

    /* ---------------- 内部实现 ---------------- */

    private void collect(long parentKey,
                         Map<Long, List<ProductCategory>> childrenByParent,
                         Map<Long, ProductCategory> byId,
                         Map<Long, Long> childCounts,
                         List<CategoryVO> out) {
        for (ProductCategory category : childrenByParent.getOrDefault(parentKey, List.of())) {
            out.add(toVO(category, byId, childCounts.getOrDefault(category.getId(), 0L)));
            collect(category.getId(), childrenByParent, byId, childCounts, out);
        }
    }

    private CategoryVO toVO(ProductCategory category, Map<Long, ProductCategory> byId, long childrenCount) {
        List<String> path = pathOf(category, byId);
        int depth = Math.max(path.size(), 1);
        String parentName = depth <= 1 ? null : path.get(depth - 2);
        return new CategoryVO(
                category.getId(),
                category.getName(),
                category.getParentId(),
                parentName,
                category.getSortNo(),
                category.getEnabled(),
                countProducts(category.getId(), null),
                childrenCount,
                depth,
                String.join(" / ", path),
                category.getCreatedAt());
    }

    /** 从根到自己的名称链；父子指针成环时靠 MAX_WALK 截断，不会死循环 */
    private List<String> pathOf(ProductCategory category, Map<Long, ProductCategory> byId) {
        LinkedList<String> names = new LinkedList<>();
        ProductCategory cursor = category;
        int guard = 0;
        while (cursor != null && guard++ < MAX_WALK) {
            names.addFirst(cursor.getName());
            long parentId = parentOf(cursor);
            if (parentId == ROOT_PARENT_ID) {
                break;
            }
            cursor = byId.get(parentId);
        }
        return names;
    }

    private Set<Long> resolveVisible(String keyword,
                                     Integer enabled,
                                     List<ProductCategory> all,
                                     Map<Long, ProductCategory> byId) {
        Set<Long> visible = new LinkedHashSet<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            for (ProductCategory category : all) {
                if (category.getName() == null || !category.getName().contains(kw)) {
                    continue;
                }
                // 命中的节点 + 它的祖先链，保证缩进层级完整
                ProductCategory cursor = category;
                int guard = 0;
                while (cursor != null && guard++ < MAX_WALK) {
                    if (!visible.add(cursor.getId())) {
                        break;
                    }
                    long parentId = parentOf(cursor);
                    cursor = parentId == ROOT_PARENT_ID ? null : byId.get(parentId);
                }
            }
            return visible;
        }
        for (ProductCategory category : all) {
            if (enabled == null || Objects.equals(category.getEnabled(), enabled)) {
                visible.add(category.getId());
            }
        }
        return visible;
    }

    private Map<Long, Long> countChildrenGrouped(List<ProductCategory> all) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (ProductCategory category : all) {
            long parentId = parentOf(category);
            if (parentId != ROOT_PARENT_ID) {
                counts.merge(parentId, 1L, Long::sum);
            }
        }
        return counts;
    }

    private long parentOf(ProductCategory category) {
        Long parentId = category.getParentId();
        return parentId == null || parentId < 0 ? ROOT_PARENT_ID : parentId;
    }

    private long normalizeParentId(Long parentId) {
        return parentId == null || parentId < 0 ? ROOT_PARENT_ID : parentId;
    }

    /**
     * 多级分类的合法性校验。
     *
     * <p>层级不再限制，但有两条红线：不能挂在自己身上，也不能挂到自己的子孙下面（会成环）。
     */
    private void checkParent(long parentId, Long selfId) {
        if (parentId == ROOT_PARENT_ID) {
            return;
        }
        if (selfId != null && selfId == parentId) {
            throw new BizException(ErrorCode.CONFLICT, "不能把自己设为上级分类");
        }
        ProductCategory parent = productCategoryMapper.selectById(parentId);
        if (parent == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "上级分类不存在: " + parentId);
        }
        if (selfId == null) {
            return;
        }
        // 从目标父级往上爬，撞到自己说明目标是自己的子孙
        ProductCategory cursor = parent;
        int guard = 0;
        while (cursor != null && guard++ < MAX_WALK) {
            if (Objects.equals(cursor.getId(), selfId)) {
                throw new BizException(ErrorCode.CONFLICT, "不能把分类挂到它自己的子分类下，这样会让分类树成环");
            }
            long nextParent = parentOf(cursor);
            cursor = nextParent == ROOT_PARENT_ID ? null : productCategoryMapper.selectById(nextParent);
        }
    }

    private void checkNameUnique(long parentId, String name, Long excludeId) {
        LambdaQueryWrapper<ProductCategory> wrapper = Wrappers.lambdaQuery(ProductCategory.class)
                .eq(ProductCategory::getParentId, parentId)
                .eq(ProductCategory::getName, name)
                .ne(excludeId != null, ProductCategory::getId, excludeId);
        Long count = productCategoryMapper.selectCount(wrapper);
        if (count != null && count > 0) {
            throw new BizException(ErrorCode.CONFLICT, "同一上级下已存在分类: " + name);
        }
    }

    /** 停用一个分类前，它自己连同所有子孙下面不能还有在售商品 */
    private void checkEnabledSwitch(Long categoryId, Integer enabled) {
        if (enabled == null || enabled == 1) {
            return;
        }
        long onSale = 0;
        for (Long id : selfAndDescendantIds(categoryId)) {
            onSale += countProducts(id, "ON_SALE");
        }
        if (onSale > 0) {
            throw new BizException(ErrorCode.CONFLICT,
                    "该分类（含子分类）下还有 " + onSale + " 个在售商品，请先下架再停用分类");
        }
    }

    private long countChildren(Long parentId) {
        Long count = productCategoryMapper.selectCount(
                Wrappers.lambdaQuery(ProductCategory.class).eq(ProductCategory::getParentId, parentId));
        return count == null ? 0L : count;
    }

    private long countProducts(Long categoryId, String status) {
        if (categoryId == null) {
            return 0L;
        }
        Long count = productMapper.selectCount(Wrappers.lambdaQuery(Product.class)
                .eq(Product::getCategoryId, categoryId)
                .eq(StringUtils.hasText(status), Product::getStatus, status));
        return count == null ? 0L : count;
    }
}
