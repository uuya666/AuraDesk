package com.example.csagent.ai.rag;

import com.example.csagent.ai.service.WeatherService;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 天气地址向量索引：一条文档对应一个城市别名（省 / 市 / 区县）。
 *
 * <p>别名逐条入库而不是拼成长文本，命中分数更集中，也能定位是靠哪个词命中的。
 * 使用独立于知识库的 VectorStore，避免两个业务域互相污染检索结果。
 */
@Service
public class WeatherVectorService {

    private static final Logger log = LoggerFactory.getLogger(WeatherVectorService.class);

    /**
     * 语义兜底命中结果。
     *
     * @param city       命中的城市；有歧义时为 null，见 {@link #candidates()}
     * @param alias      命中的是哪个地址词，用于回话术和排查
     * @param candidates 有歧义时的候选城市（同一区县名落在多个城市）
     */
    public record Match(WeatherService.City city, String alias, double score, List<WeatherService.City> candidates) {
        public boolean isAmbiguous() {
            return city == null && !candidates.isEmpty();
        }
    }

    private final VectorStore weatherVectorStore;
    private final WeatherService weatherService;
    private final double threshold;
    private final Set<String> indexedIds = ConcurrentHashMap.newKeySet();

    public WeatherVectorService(@Qualifier("weatherVectorStore") VectorStore weatherVectorStore,
                                WeatherService weatherService,
                                @Value("${app.ai.weather.similarity-threshold:0.18}") double threshold) {
        this.weatherVectorStore = weatherVectorStore;
        this.weatherService = weatherService;
        this.threshold = threshold;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            refresh();
        } catch (Exception e) {
            // 索引失败只降级成「只能精确匹配」，不能让整个服务起不来
            log.error("天气地址向量索引失败，地址匹配将只走规则表", e);
        }
    }

    /** 全量重建：城市清单是代码里的常量，启动建一次就够，不需要定时刷新 */
    public synchronized void refresh() {
        if (!indexedIds.isEmpty()) {
            weatherVectorStore.delete(new ArrayList<>(indexedIds));
            indexedIds.clear();
        }

        List<Document> documents = new ArrayList<>();
        for (WeatherService.City city : weatherService.allCities()) {
            Set<String> aliases = new LinkedHashSet<>();
            aliases.add(city.name());
            aliases.add(city.province());
            aliases.addAll(city.aliases());

            int seq = 0;
            for (String alias : aliases) {
                // 文本里带一次城市名做上下文：单看「西湖区」向量太空，加上「杭州」更稳
                String text = alias + " " + city.name();
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("cityCode", city.code());
                metadata.put("city", city.name());
                metadata.put("alias", alias);
                documents.add(Document.builder()
                        .id("weather-" + city.code() + "-" + seq++)
                        .text(text)
                        .metadata(metadata)
                        .build());
            }
        }

        weatherVectorStore.add(documents);
        documents.forEach(doc -> indexedIds.add(doc.getId()));
        log.info("天气地址向量索引完成：{} 个城市 / {} 条地址，阈值 {}",
                weatherService.allCities().size(), documents.size(), threshold);
    }

    /**
     * 地址语义匹配。
     *
     * <p>分低于阈值就当没命中 —— 宁可回答「暂未覆盖」，也不要拿一个不相干城市的天气
     * 去糊弄客户（客服场景里这比说不知道更糟）。
     *
     * <p>取 Top-5 而不是 Top-1：同一个区县名可能落在多个城市（朝阳区、长安区），
     * 需要看前几名来判断是不是有歧义，Top-1 会随机挑一个然后「自信地答错」。
     */
    public Optional<Match> match(String address) {
        if (address == null || address.isBlank() || indexedIds.isEmpty()) {
            return Optional.empty();
        }
        List<Document> documents = weatherVectorStore.similaritySearch(SearchRequest.builder()
                .query(address)
                .topK(5)
                .similarityThreshold(threshold)
                .build());
        if (documents == null || documents.isEmpty()) {
            return Optional.empty();
        }

        Map<String, WeatherService.City> hits = new LinkedHashMap<>();
        String hitAlias = null;
        double hitScore = 0;
        for (Document doc : documents) {
            String alias = String.valueOf(doc.getMetadata().getOrDefault("alias", ""));
            WeatherService.City city = weatherService.byCode(
                    String.valueOf(doc.getMetadata().getOrDefault("cityCode", "")));
            if (city == null || !looksAlike(address, city, alias)) {
                continue;
            }
            if (hits.isEmpty()) {
                hitAlias = alias;
                hitScore = doc.getScore() == null ? 0 : doc.getScore();
            }
            hits.putIfAbsent(city.code(), city);
        }

        if (hits.isEmpty()) {
            // 分数够了但字面完全不沾边 —— 典型是哈希向量把「昆山」算成「重庆」
            log.debug("天气向量命中被字面校验拦下：address={} top={}", address,
                    documents.get(0).getMetadata().get("city"));
            return Optional.empty();
        }
        if (hits.size() == 1) {
            return Optional.of(new Match(hits.values().iterator().next(), hitAlias, hitScore, List.of()));
        }
        return Optional.of(new Match(null, hitAlias, hitScore, new ArrayList<>(hits.values())));
    }

    /**
     * 字面护栏：向量分数只是「像不像」，不是「是不是」。
     *
     * <p>本地哈希 embedding 比的是字与字的共现，不携带地理语义 ——
     * 实测「昆山」和「重庆」能算出 0.16 的相似度。所以命中之后再做一次廉价校验：
     * 地址里至少得出现命中的地址词或城市名的首字（「杭洲」→「杭」），否则一律视为误命中。
     *
     * <p>换成真实 embedding 后这层可以放宽，但在客服场景里留着不亏：
     * 答错一个城市的天气，比说「查不到」伤害大得多。
     */
    private boolean looksAlike(String address, WeatherService.City city, String alias) {
        if (!alias.isEmpty() && address.contains(alias.substring(0, 1))) {
            return true;
        }
        String name = city.name();
        return !name.isEmpty() && address.contains(name.substring(0, 1));
    }
}
