package com.example.csagent.recommend.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.product.entity.Product;
import com.example.csagent.product.mapper.ProductMapper;
import com.example.csagent.product.service.ProductCategoryService;
import com.example.csagent.product.service.ProductVectorService;
import com.example.csagent.recommend.dto.ProductNeedRequest;
import com.example.csagent.recommend.model.NeedProfile;
import com.example.csagent.recommend.model.RecommendStatus;
import com.example.csagent.recommend.service.ProductAdvisorService;
import com.example.csagent.recommend.support.NeedParser;
import com.example.csagent.recommend.support.ProductMatcher;
import com.example.csagent.recommend.vo.AdvisorStatusVO;
import com.example.csagent.recommend.vo.NeedProfileVO;
import com.example.csagent.recommend.vo.ProductMatchVO;
import com.example.csagent.recommend.vo.ProductRecommendVO;
import com.example.csagent.recommend.vo.RecommendStageVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 商品推荐智能体实现。
 *
 * <p>链路（每一步都会写进 {@code stages}，出问题能一眼看出断在哪）：
 * <pre>
 * ① 需求解析  自然语言 → 品类 / 关键词 / 硬要求 / 排除项 / 预算 / 场景
 * ② 向量召回  pgvector 语义检索（真实 embedding，换个说法也能找到）
 * ③ 约束打分  语义分 × 约束满足度 → 匹配度，硬约束直接淘汰
 * ④ 多轮降级  严格 → 放宽预算 → 只按品类；仍为空则给同类兜底
 * ⑤ 组织出参  商品名称 / 核心属性 / 推荐理由 / 匹配度 + 人话提示
 * </pre>
 *
 * <p>「没找到」不抛异常：客户看到的是改写建议，而不是一个 500。
 */
@Service
public class ProductAdvisorServiceImpl implements ProductAdvisorService {

    private static final Logger log = LoggerFactory.getLogger(ProductAdvisorServiceImpl.class);

    /** 一次推荐尝试：query 与打分口径一起换，避免「放宽了条件但检索串没变」 */
    private record Attempt(String label, String query, NeedProfile profile, boolean strict) {
    }

    private final NeedParser needParser;
    private final ProductMatcher matcher;
    private final ProductVectorService productVectorService;
    private final ProductMapper productMapper;
    private final ProductCategoryService productCategoryService;

    private final int defaultTopK;
    private final int recallFactor;
    private final double relaxRatio;
    private final double minMatch;
    private final double minMatchRelaxed;
    private final String embeddingModel;
    private final int dimensions;
    private final double similarityThreshold;
    private final String embeddingProvider;

    public ProductAdvisorServiceImpl(NeedParser needParser,
                                     ProductMatcher matcher,
                                     ProductVectorService productVectorService,
                                     ProductMapper productMapper,
                                     ProductCategoryService productCategoryService,
                                     @Value("${app.ai.recommend.default-top-k:3}") int defaultTopK,
                                     @Value("${app.ai.recommend.recall-factor:4}") int recallFactor,
                                     @Value("${app.ai.recommend.relax-budget-ratio:0.30}") double relaxRatio,
                                     @Value("${app.ai.recommend.min-match:0.45}") double minMatch,
                                     @Value("${app.ai.recommend.min-match-relaxed:0.35}") double minMatchRelaxed,
                                     @Value("${app.ai.embedding.model:text-embedding-v4}") String embeddingModel,
                                     @Value("${app.ai.rag.dimensions:1024}") int dimensions,
                                     @Value("${app.ai.rag.similarity-threshold:0.35}") double similarityThreshold,
                                     @Value("${app.ai.embedding.provider:dashscope}") String embeddingProvider) {
        this.needParser = needParser;
        this.matcher = matcher;
        this.productVectorService = productVectorService;
        this.productMapper = productMapper;
        this.productCategoryService = productCategoryService;
        this.defaultTopK = defaultTopK;
        this.recallFactor = Math.max(1, recallFactor);
        this.relaxRatio = Math.max(0, relaxRatio);
        this.minMatch = minMatch;
        this.minMatchRelaxed = minMatchRelaxed;
        this.embeddingModel = embeddingModel;
        this.dimensions = dimensions;
        this.similarityThreshold = similarityThreshold;
        this.embeddingProvider = embeddingProvider;
    }

    @Override
    public ProductRecommendVO recommend(ProductNeedRequest request) {
        long start = System.currentTimeMillis();
        String message = request.message() == null ? "" : request.message().trim();
        int topK = request.topK() == null ? defaultTopK : Math.min(Math.max(request.topK(), 1), 10);

        List<RecommendStageVO> stages = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();

        try {
            // ---------- ① 需求解析 ----------
            NeedProfile need = needParser.parse(message);
            boolean parseDegraded = NeedProfile.SOURCE_RULE.equals(need.source());
            stages.add(new RecommendStageVO("需求解析", 1, need.isEmpty() ? 0 : 1,
                    (need.summary().isEmpty() ? "未识别出有效需求" : need.summary())
                            + (parseDegraded ? "（模型未返回，已用规则解析）" : "")));

            if (need.isEmpty()) {
                suggestions.add("加上想买的品类，例如「想买一副降噪耳机」");
                suggestions.add("补一句用途或预算，例如「办公室用，1000 以内」");
                return build(message, need, List.of(), RecommendStatus.EMPTY,
                        "没能从这句话里识别出想买的商品，补充一下品类或用途我再找找",
                        suggestions, parseDegraded, stages, start);
            }

            // ---------- ② 向量召回 + ③ 约束打分 + ④ 多轮降级 ----------
            boolean vectorDown = !productVectorService.isReady();
            int recall = Math.max(topK * recallFactor, 12);

            List<Attempt> attempts = new ArrayList<>();
            attempts.add(new Attempt("严格匹配", message, need, true));
            NeedProfile budgetRelaxed = need.relaxBudget(raiseOf(need));
            attempts.add(new Attempt("放宽预算", budgetRelaxed.toQuery(), budgetRelaxed, false));
            attempts.add(new Attempt("仅按品类", need.onlyCategory().toQuery(), need.onlyCategory(), false));

            List<ProductMatcher.Scored> chosen = null;
            String chosenLabel = "";
            for (Attempt attempt : attempts) {
                List<ProductMatcher.Scored> scored = retrieveAndScore(attempt, recall, topK, stages);
                if (scored != null && !scored.isEmpty()) {
                    chosen = scored;
                    chosenLabel = attempt.label();
                    break;
                }
                if (vectorDown) {
                    break;   // 向量库不可用，三轮结果一样，别重复打接口
                }
            }

            // 向量一条都没召回：可能是索引未就绪，也可能 query 太口语化，用规范化串再试一次
            if ((chosen == null || chosen.isEmpty()) && !vectorDown) {
                List<ProductVectorService.Hit> retry = safeSearch(need.toQuery(), recall);
                if (!retry.isEmpty()) {
                    chosen = scoreAll(retry, need, false, topK, minMatchRelaxed, null);
                    chosenLabel = "换检索词重试";
                    stages.add(new RecommendStageVO("换检索词重试", retry.size(),
                            chosen == null ? 0 : chosen.size(), "用「" + need.toQuery() + "」重新召回"));
                }
            }

            if (chosen != null && !chosen.isEmpty()) {
                boolean relaxed = !"严格匹配".equals(chosenLabel);
                if (relaxed) {
                    addRelaxSuggestions(need, suggestions);
                }
                String notice = relaxed
                        ? "严格条件下没有完全符合的，已" + relaxDescription(chosenLabel) + "，以下结果供参考"
                        : "按您的要求找到 " + chosen.size() + " 件商品";
                return build(message, need, chosen, relaxed ? RecommendStatus.RELAXED : RecommendStatus.OK,
                        notice, suggestions, parseDegraded || vectorDown, stages, start);
            }

            // ---------- 向量不可用：数据库关键词兜底 ----------
            if (vectorDown) {
                List<ProductVectorService.Hit> byKeyword = searchByKeyword(need, Math.max(topK, 3));
                stages.add(new RecommendStageVO("关键词兜底", byKeyword.size(), byKeyword.size(),
                        vectorDown ? "向量索引未就绪，改用数据库关键词匹配" : "语义无结果，改用关键词匹配"));
                if (!byKeyword.isEmpty()) {
                    // 关键词兜底不卡门槛：字面命中就算可用，门槛会把它全过滤掉
                    List<ProductMatcher.Scored> scored = scoreAll(byKeyword, need, false, topK, 0, null);
                    suggestions.add("向量服务恢复后结果会更准，可稍后重试");
                    return build(message, need, scored, RecommendStatus.DEGRADED,
                            "语义检索暂时不可用，已改用关键词匹配，结果可能不够精准",
                            suggestions, true, stages, start);
                }
            }

            // ---------- ⑤ 仍无匹配：同类兜底 + 改写建议 ----------
            List<ProductMatcher.Scored> fallback = fallbackList(topK);
            stages.add(new RecommendStageVO("同类兜底", fallback.size(), fallback.size(),
                    "没有符合需求的商品，展示在售商品供参考"));
            suggestions.addAll(emptySuggestions(need));

            return build(message, need, fallback, RecommendStatus.EMPTY,
                    "没有找到符合这些条件的商品。以下是店内同类在售商品，仅供参考；也可以换个说法或放宽条件再试",
                    suggestions, parseDegraded, stages, start);

        } catch (Exception e) {
            // 兜底中的兜底：不把异常抛给前端，明确告知不可用
            log.error("商品推荐失败, message={}", message, e);
            stages.add(new RecommendStageVO("执行失败", 0, 0, brief(e.getMessage())));
            NeedProfile empty = new NeedProfile("", List.of(), List.of(), List.of(), null, null, "",
                    NeedProfile.SOURCE_RULE);
            return build(message, empty, List.of(), RecommendStatus.FAILED,
                    "智能导购暂时不可用，请稍后重试，或直接在商品管理里按名称搜索",
                    List.of("稍后重试", "换个方式描述需求"), true, stages, start);
        }
    }

    @Override
    public AdvisorStatusVO status() {
        return new AdvisorStatusVO(productVectorService.isReady(), productVectorService.indexedCount(),
                embeddingModel, dimensions, similarityThreshold, embeddingProvider);
    }

    // ---------------- 内部步骤 ----------------

    /**
     * 一轮「召回 + 打分」。
     *
     * @return 该轮通过的结果（已按匹配度倒序取 topK）；空列表表示这轮没结果
     */
    private List<ProductMatcher.Scored> retrieveAndScore(Attempt attempt, int recall, int topK,
                                                         List<RecommendStageVO> stages) {
        List<ProductVectorService.Hit> hits = safeSearch(attempt.query(), recall);
        if (hits.isEmpty()) {
            stages.add(new RecommendStageVO(attempt.label(), 0, 0, "向量未召回候选"));
            return List.of();
        }
        Map<String, Integer> rejectStats = new LinkedHashMap<>();
        List<ProductMatcher.Scored> scored = scoreAll(hits, attempt.profile(), attempt.strict(), topK,
                attempt.strict() ? minMatch : minMatchRelaxed, rejectStats);
        if (scored == null || scored.isEmpty()) {
            stages.add(new RecommendStageVO(attempt.label(), hits.size(), 0,
                    rejectStats.isEmpty() ? "候选匹配度都低于门槛" : "主要淘汰原因：" + topReason(rejectStats)));
            return List.of();
        }
        stages.add(new RecommendStageVO(attempt.label(), hits.size(), scored.size(),
                "取前 " + scored.size() + " 件，最高匹配度 " + Math.round(scored.get(0).match() * 100) + "%"));
        return scored;
    }

    /** 打分 → 过滤淘汰 → 去重（同一商品在多轮只留最高分）→ 排序 → 截断 */
    private List<ProductMatcher.Scored> scoreAll(List<ProductVectorService.Hit> hits, NeedProfile need,
                                                 boolean strict, int topK, double minMatch,
                                                 Map<String, Integer> rejectStats) {
        Map<Long, ProductMatcher.Scored> best = new LinkedHashMap<>();
        for (ProductVectorService.Hit hit : hits) {
            ProductMatcher.Scored scored = matcher.score(hit, need, strict);
            if (scored.rejected()) {
                if (rejectStats != null) {
                    rejectStats.merge(scored.rejectReason(), 1, Integer::sum);
                }
                continue;
            }
            if (scored.match() < minMatch) {
                if (rejectStats != null) {
                    rejectStats.merge("匹配度低于 " + Math.round(minMatch * 100) + "%", 1, Integer::sum);
                }
                continue;
            }
            best.merge(hit.productId(), scored,
                    (a, b) -> a.match() >= b.match() ? a : b);
        }
        return best.values().stream()
                .sorted(Comparator.comparingDouble(ProductMatcher.Scored::match).reversed())
                .limit(topK)
                .toList();
    }

    /** 向量检索包一层 try/catch：单次超时不该让整个推荐失败，交给上层降级 */
    private List<ProductVectorService.Hit> safeSearch(String query, int recall) {
        if (query == null || query.isBlank() || !productVectorService.isReady()) {
            return List.of();
        }
        try {
            return productVectorService.search(query, recall);
        } catch (Exception e) {
            log.warn("向量检索失败，query={}：{}", query, e.getMessage());
            return List.of();
        }
    }

    /**
     * 关键词兜底：不走 embedding，直接在 MySQL 里按商品名/描述/分类 LIKE。
     *
     * <p>这是最后一道防线——embedding 接口欠费、pgvector 未建表、网络不通时，
     * 至少「搜『耳机』能找到耳机」，而不是整页不可用。
     */
    private List<ProductVectorService.Hit> searchByKeyword(NeedProfile need, int limit) {
        List<String> words = new ArrayList<>();
        if (!need.category().isBlank()) {
            words.add(need.category());
        }
        need.keywords().stream().filter(k -> !words.contains(k)).limit(2).forEach(words::add);
        need.requirements().stream().filter(r -> !words.contains(r)).limit(2).forEach(words::add);
        if (words.isEmpty()) {
            words.add(need.scene());
        }
        if (words.isEmpty() || words.get(0).isBlank()) {
            return List.of();
        }

        try {
            Map<Long, String> paths = productCategoryService.pathMap();
            List<Long> matchedCategoryIds = paths.entrySet().stream()
                    .filter(e -> words.stream().anyMatch(w -> e.getValue().contains(w)))
                    .map(Map.Entry::getKey)
                    .toList();

            LambdaQueryWrapper<Product> wrapper = Wrappers.lambdaQuery(Product.class)
                    .eq(Product::getStatus, "ON_SALE")
                    .gt(Product::getStock, 0)
                    .and(q -> {
                        for (int i = 0; i < words.size(); i++) {
                            String word = words.get(i);
                            if (i == 0) {
                                q.like(Product::getName, word)
                                        .or().like(Product::getDescription, word);
                            } else {
                                q.or().like(Product::getName, word)
                                        .or().like(Product::getDescription, word);
                            }
                        }
                        if (!matchedCategoryIds.isEmpty()) {
                            q.or().in(Product::getCategoryId, matchedCategoryIds);
                        }
                    })
                    .orderByDesc(Product::getUpdatedAt)
                    .last("LIMIT " + Math.max(1, Math.min(limit, 20)));

            List<Product> products = productMapper.selectList(wrapper);
            List<ProductVectorService.Hit> hits = new ArrayList<>(products.size());
            for (Product product : products) {
                hits.add(new ProductVectorService.Hit(
                        product.getId(), product.getProductNo(), product.getName(),
                        paths.getOrDefault(product.getCategoryId(), "未分类"),
                        product.getDescription() == null ? "" : product.getDescription(),
                        product.getPrice() == null ? "-" : product.getPrice().toPlainString(),
                        String.valueOf(product.getStock()), product.getUnit(), product.getStatus(),
                        // 没有余弦值，给一个中性分：表示「字面命中，但没有语义置信度」
                        0.50));
            }
            return hits;
        } catch (Exception e) {
            log.warn("关键词兜底也失败了：{}", e.getMessage());
            return List.of();
        }
    }

    /** 同类兜底：在售、有库存，按更新时间倒序。不假装匹配，出参里 fallback=true */
    private List<ProductMatcher.Scored> fallbackList(int topK) {
        try {
            List<Product> products = productMapper.selectList(Wrappers.lambdaQuery(Product.class)
                    .eq(Product::getStatus, "ON_SALE")
                    .gt(Product::getStock, 0)
                    .orderByDesc(Product::getUpdatedAt)
                    .last("LIMIT " + Math.max(1, Math.min(topK, 10))));
            Map<Long, String> paths = productCategoryService.pathMap();
            List<ProductMatcher.Scored> list = new ArrayList<>(products.size());
            for (Product product : products) {
                ProductVectorService.Hit hit = new ProductVectorService.Hit(
                        product.getId(), product.getProductNo(), product.getName(),
                        paths.getOrDefault(product.getCategoryId(), "未分类"),
                        product.getDescription() == null ? "" : product.getDescription(),
                        product.getPrice() == null ? "-" : product.getPrice().toPlainString(),
                        String.valueOf(product.getStock()), product.getUnit(), product.getStatus(), 0);
                list.add(new ProductMatcher.Scored(hit, 0, 0, 0, 0, false, null,
                        List.of("同类在售商品，供参考"), List.of()));
            }
            return list;
        } catch (Exception e) {
            log.warn("兜底商品查询失败：{}", e.getMessage());
            return List.of();
        }
    }

    // ---------------- 出参组装 ----------------

    private ProductRecommendVO build(String query, NeedProfile need,
                                     List<ProductMatcher.Scored> items, RecommendStatus status,
                                     String notice, List<String> suggestions, boolean degraded,
                                     List<RecommendStageVO> stages, long start) {
        List<ProductMatchVO> list = new ArrayList<>(items.size());
        int rank = 1;
        for (ProductMatcher.Scored scored : items) {
            ProductVectorService.Hit hit = scored.hit();
            BigDecimal price = ProductMatcher.parseMoney(hit.price());
            list.add(new ProductMatchVO(
                    rank++,
                    hit.productId(),
                    hit.productNo(),
                    hit.name(),
                    hit.category(),
                    price,
                    ProductMatcher.moneyText(price),
                    ProductMatcher.parseInt(hit.stock()),
                    hit.unit(),
                    hit.status(),
                    ProductMatcher.coreAttributes(hit),
                    scored.reasons(),
                    scored.warnings(),
                    scored.match(),
                    (int) Math.round(scored.match() * 100),
                    scored.semantic(),
                    scored.constraint(),
                    status == RecommendStatus.EMPTY
            ));
        }
        return new ProductRecommendVO(
                query,
                new NeedProfileVO(need.category(), need.keywords(), need.requirements(), need.excludes(),
                        need.budgetMin(), need.budgetMax(), need.budgetText(), need.scene(),
                        need.summary(), need.source()),
                List.copyOf(list),
                list.size(),
                status.name(),
                notice,
                List.copyOf(new LinkedHashSet<>(suggestions)),
                degraded,
                List.copyOf(stages),
                System.currentTimeMillis() - start
        );
    }

    private void addRelaxSuggestions(NeedProfile need, List<String> suggestions) {
        if (need.budgetMax() != null) {
            suggestions.add("把预算放宽到 " + plain(need.budgetMax().add(raiseOf(need))) + " 元，可选范围会更大");
        }
        if (!need.excludes().isEmpty()) {
            suggestions.add("去掉「" + need.excludes().get(0) + "」这个排除条件再试试");
        }
    }

    private List<String> emptySuggestions(NeedProfile need) {
        List<String> list = new ArrayList<>();
        if (need.budgetMax() != null) {
            list.add("预算提高到 " + plain(need.budgetMax().multiply(new BigDecimal("1.5"))) + " 元左右，可能有更合适的选择");
        }
        if (!need.requirements().isEmpty()) {
            list.add("「" + need.requirements().get(0) + "」这类要求可以适当放宽，或换个相近说法");
        }
        if (!need.excludes().isEmpty()) {
            list.add("排除条件「" + need.excludes().get(0) + "」可能过滤掉了可选项");
        }
        list.add("补充使用场景，例如「办公室用」「送长辈」，我能找得更准");
        return list;
    }

    /** 取出现最多的淘汰原因；数量相同按首次出现顺序，保证同一输入输出稳定 */
    private static String topReason(Map<String, Integer> stats) {
        return stats.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(e -> e.getKey() + " × " + e.getValue())
                .orElse("未知");
    }

    private String relaxDescription(String label) {
        return switch (label) {
            case "放宽预算" -> "上调预算上限、去掉排除条件后重新检索";
            case "仅按品类" -> "只保留品类与核心需求重新检索";
            default -> "换了个检索说法重新查找";
        };
    }

    /** 放宽幅度：预算的 30%，至少 50 元（否则 39 元的杯子放宽 12 块没意义） */
    private BigDecimal raiseOf(NeedProfile need) {
        if (need.budgetMax() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal byRatio = need.budgetMax().multiply(BigDecimal.valueOf(relaxRatio));
        return byRatio.max(new BigDecimal("50")).setScale(0, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private static String brief(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 160 ? value.substring(0, 160) + "…" : value;
    }
}
