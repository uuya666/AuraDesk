package com.example.csagent.config;

import com.example.csagent.ai.rag.LocalEmbeddingModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * RAG 基础设施：EmbeddingModel + 向量库。
 *
 * <p>知识库与商品走 PostgreSQL 的 pgvector（各自一张表，检索不串域），
 * 天气地址这类「进程内临时索引」仍用 SimpleVectorStore——没必要为它多建一张表，
 * 重启重算也就一百多条。
 *
 * <p>主向量模型是真实 embedding（默认阿里云百炼 text-embedding-v4，1024 维，OpenAI 兼容协议），
 * 能识别「送长辈的礼物」与「足浴盆」这类语义关系；本地哈希向量只作为没配 Key 时的兜底。
 * pgvector 表的列类型是 {@code vector(1024)}，维度必须与 {@code app.ai.rag.dimensions} 一致，
 * 换模型（维度变化）时要重建两张向量表，否则写入会直接报维度不匹配。
 */
@Configuration
public class RagConfig {

    private static final Logger log = LoggerFactory.getLogger(RagConfig.class);

    /** 天气地址索引用的本地维度：几十上百条城市名，384 维够用，且不依赖外网 */
    private static final int LOCAL_DIMENSIONS = 384;

    private final JdbcTemplate pgJdbcTemplate;
    private final int dimensions;
    private final String knowledgeTable;
    private final String productTable;
    private final String provider;
    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public RagConfig(@Qualifier("pgJdbcTemplate") JdbcTemplate pgJdbcTemplate,
                     @Value("${app.ai.rag.dimensions:1024}") int dimensions,
                     @Value("${app.ai.rag.knowledge-table:knowledge_vector_store}") String knowledgeTable,
                     @Value("${app.ai.rag.product-table:product_vector_store}") String productTable,
                     @Value("${app.ai.embedding.provider:dashscope}") String provider,
                     @Value("${app.ai.embedding.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}") String baseUrl,
                     @Value("${app.ai.embedding.api-key:}") String apiKey,
                     @Value("${app.ai.embedding.model:text-embedding-v4}") String model) {
        this.pgJdbcTemplate = pgJdbcTemplate;
        this.dimensions = dimensions;
        this.knowledgeTable = knowledgeTable;
        this.productTable = productTable;
        this.provider = provider;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
    }

    /**
     * 主向量模型。
     *
     * <p>{@code provider=local} 或没配 Key 时退回本地哈希向量：服务照常启动，
     * 只是语义能力降级为「认字词」，日志里会明确告警，避免线上静默变傻。
     * 标 {@code @Primary} 是因为 OpenAI starter 也会配一个指向 api.openai.com 的 Bean。
     */
    @Bean
    @Primary
    public EmbeddingModel embeddingModel() {
        if (!"local".equalsIgnoreCase(provider) && apiKey != null && !apiKey.isBlank()) {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .embeddingsPath("/embeddings")
                    .build();
            OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                    .model(model)
                    .dimensions(dimensions)
                    .encodingFormat("float")
                    .build();
            log.info("向量模型：{}（{} 维，{}）", model, dimensions, baseUrl);
            // MetadataMode.NONE：只把 Document 正文送去向量化，不掺 metadata。
            // 商品/知识库文档的正文已经是拼好的可读条目，掺 metadata 反而稀释语义。
            return new OpenAiEmbeddingModel(api, MetadataMode.NONE, options);
        }
        log.warn("未配置 embedding Key（app.ai.embedding.api-key），退回本地哈希向量 {} 维；"
                + "语义检索只能匹配共享字词，换真实模型请配置 Key 并把 rag.dimensions 改成对应维度", LOCAL_DIMENSIONS);
        return new LocalEmbeddingModel(LOCAL_DIMENSIONS);
    }

    /** 知识库向量（@Primary：现有按类型注入 VectorStore 的地方都指向它） */
    @Bean
    @Primary
    public VectorStore knowledgeVectorStore(EmbeddingModel embeddingModel) {
        return pgVectorStore(embeddingModel, knowledgeTable);
    }

    /** 商品向量：商品资料按「id / 分类 / 名称 / 描述」四段写成文档，供客服按语义找货 */
    @Bean
    public VectorStore productVectorStore(EmbeddingModel embeddingModel) {
        return pgVectorStore(embeddingModel, productTable);
    }

    /**
     * 天气地址向量：城市名 / 省份 / 区县别名各存一条，供地址模糊匹配兜底（进程内，不落库）。
     *
     * <p>刻意用本地哈希而不是主模型：索引有一百多条，每次启动都调远程 embedding
     * 既慢又花钱，而城市名匹配只需要「字面相近」，本地向量足够。
     * 这个 Store 自己写自己查，与主向量空间不通也没关系。
     */
    @Bean
    public VectorStore weatherVectorStore() {
        return SimpleVectorStore.builder(new LocalEmbeddingModel(LOCAL_DIMENSIONS)).build();
    }

    private VectorStore pgVectorStore(EmbeddingModel embeddingModel, String table) {
        return PgVectorStore.builder(pgJdbcTemplate, embeddingModel)
                .schemaName("public")
                .vectorTableName(table)
                // 主键用 text：知识库写 article:12、商品写 product:7，
                // 排查时一眼能看出这条向量对应的业务行；uuid 还得反查
                .idType(PgVectorStore.PgIdType.TEXT)
                .dimensions(dimensions)
                .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
                .indexType(PgVectorStore.PgIndexType.HNSW)
                .initializeSchema(true)
                .build();
    }
}
