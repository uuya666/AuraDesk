package com.example.csagent.product.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.product.entity.Product;
import com.example.csagent.product.mapper.ProductMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 商品向量库：把商品资料写成「条目」存进 PostgreSQL 的 pgvector，供客服按语义找货。
 *
 * <p>文档结构对齐运营侧的条目卡片，四段固定顺序，模型和人都好读：
 * <pre>
 * 商品id: 3
 * 商品分类: 家用电器 / 厨房电器
 * 商品名称: 智能电饭煲
 * 商品描述: 4L 容量，24 小时预约，内胆可拆洗
 * 参考价: 399.00 元 · 库存 12 件 · 在售
 * </pre>
 *
 * <p>商品数据本身仍在 MySQL（业务主数据），这里只存一份用于检索的语义副本；
 * 增删改后由 {@code ProductServiceImpl} 触发 {@link #refresh()}，全量重建几十条很快。
 */
@Service
public class ProductVectorService {

    private static final Logger log = LoggerFactory.getLogger(ProductVectorService.class);

    /** 检索命中的商品条目，字段与四段式文档一一对应 */
    public record Hit(long productId, String productNo, String name, String category,
                      String description, String price, String stock, String unit,
                      String status, double score) {
    }

    private final VectorStore productVectorStore;
    private final ProductMapper productMapper;
    private final ProductCategoryService productCategoryService;
    private final double similarityThreshold;
    private final int batchSize;
    private final Set<String> indexedIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean ready = new AtomicBoolean(false);

    public ProductVectorService(@Qualifier("productVectorStore") VectorStore productVectorStore,
                                ProductMapper productMapper,
                                ProductCategoryService productCategoryService,
                                @Value("${app.ai.rag.similarity-threshold:0.35}") double similarityThreshold,
                                @Value("${app.ai.embedding.batch-size:8}") int batchSize) {
        this.productVectorStore = productVectorStore;
        this.productMapper = productMapper;
        this.productCategoryService = productCategoryService;
        this.similarityThreshold = similarityThreshold;
        this.batchSize = Math.max(1, batchSize);
    }

    /** 应用起来后建索引；失败只告警，不影响商品管理与下单 */
    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            refresh();
        } catch (Exception e) {
            log.error("商品向量索引失败，语义找货将不可用", e);
        }
    }

    /** 全量重建：先删这一轮自己写过的向量，再整体重写（商品几十条，没必要做增量 diff） */
    public synchronized void refresh() {
        if (!indexedIds.isEmpty()) {
            productVectorStore.delete(new ArrayList<>(indexedIds));
            indexedIds.clear();
        }

        List<Product> products = productMapper.selectList(
                Wrappers.lambdaQuery(Product.class).orderByAsc(Product::getId));
        if (products.isEmpty()) {
            ready.set(true);
            log.info("商品为空，向量索引跳过");
            return;
        }

        Map<Long, String> categoryPaths = productCategoryService.pathMap();
        List<Document> documents = new ArrayList<>(products.size());
        for (Product product : products) {
            String id = "product:" + product.getId();
            String categoryPath = categoryPaths.getOrDefault(product.getCategoryId(), "未分类");
            String price = product.getPrice() == null ? "-"
                    : product.getPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();
            String statusText = "ON_SALE".equals(product.getStatus()) ? "在售" : "已下架";
            String description = product.getDescription() == null || product.getDescription().isBlank()
                    ? "（暂无描述）" : product.getDescription().trim();

            // 四段式正文：检索时靠它算相似度，也是给人看的条目内容
            String text = "商品id: " + product.getId() + "\n"
                    + "商品分类: " + categoryPath + "\n"
                    + "商品名称: " + product.getName() + "\n"
                    + "商品描述: " + description + "\n"
                    + "参考价: " + price + " 元 · 库存 " + product.getStock() + product.getUnit() + " · " + statusText;

            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("type", "PRODUCT");
            metadata.put("productId", product.getId());
            metadata.put("productNo", product.getProductNo());
            metadata.put("name", product.getName());
            metadata.put("category", categoryPath);
            metadata.put("description", description);
            metadata.put("price", price);
            metadata.put("stock", String.valueOf(product.getStock()));
            metadata.put("unit", product.getUnit());
            metadata.put("status", product.getStatus());
            metadata.put("statusText", statusText);

            documents.add(Document.builder()
                    .id(id)
                    .text(text)
                    .metadata(metadata)
                    .build());
        }

        // 分批写：真实 embedding 接口对单次条数有上限（百炼 v4 是 10 条/次），
        // 商品一旦上百条，整批提交会直接报错，一条都写不进去
        for (int i = 0; i < documents.size(); i += batchSize) {
            List<Document> batch = documents.subList(i, Math.min(i + batchSize, documents.size()));
            productVectorStore.add(batch);
            batch.forEach(doc -> indexedIds.add(doc.getId()));
        }
        ready.set(true);
        log.info("商品向量索引完成：{} 条，落地表 {}", documents.size(), "product_vector_store");
    }

    /**
     * 语义找货：问「能煮粥的电饭煲」也能命中「智能电饭煲 24 小时预约」。
     *
     * @param query 客户原话或运营输入的关键词
     * @param topK  返回几条，默认 3
     */
    public List<Hit> search(String query, int topK) {
        if (query == null || query.isBlank() || indexedIds.isEmpty()) {
            return List.of();
        }
        int safeTopK = Math.max(1, Math.min(topK, 20));
        List<Document> documents = productVectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(safeTopK)
                .similarityThreshold(similarityThreshold)
                .build());
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }

        List<Hit> hits = new ArrayList<>(documents.size());
        for (Document document : documents) {
            Map<String, Object> metadata = document.getMetadata();
            hits.add(new Hit(
                    toLong(metadata.get("productId")),
                    str(metadata.get("productNo")),
                    str(metadata.get("name")),
                    str(metadata.get("category")),
                    str(metadata.get("description")),
                    str(metadata.get("price")),
                    str(metadata.get("stock")),
                    str(metadata.get("unit")),
                    str(metadata.get("status")),
                    document.getScore() == null ? 0 : document.getScore()));
        }
        return hits;
    }

    public boolean isReady() {
        return ready.get();
    }

    public int indexedCount() {
        return indexedIds.size();
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
