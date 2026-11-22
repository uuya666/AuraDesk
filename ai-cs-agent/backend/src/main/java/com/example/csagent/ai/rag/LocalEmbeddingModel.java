package com.example.csagent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 本地哈希向量：中文按单字与相邻两字切分，哈希到固定维度后做 L2 归一化。
 *
 * <p>只作为「没有 embedding Key」时的兜底：能匹配共享字词，不认识同义词。
 * 现在主线走真实 embedding（见 {@code RagConfig#embeddingModel()}），
 * 这个类只剩天气地址这种进程内小索引在用，因为城市名匹配只需要字面相近。
 */
public class LocalEmbeddingModel implements EmbeddingModel {

    /** 默认维度：384 维足够几百条城市名，太小容易撞桶，太大浪费内存 */
    private static final int DEFAULT_DIMENSIONS = 384;

    private final int dimensions;

    public LocalEmbeddingModel() {
        this(DEFAULT_DIMENSIONS);
    }

    public LocalEmbeddingModel(int dimensions) {
        this.dimensions = dimensions > 0 ? dimensions : DEFAULT_DIMENSIONS;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> inputs = request.getInstructions();
        List<Embedding> embeddings = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            embeddings.add(new Embedding(vectorize(inputs.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return vectorize(document.getText());
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    /**
     * 文本 -> 向量。
     *
     * <p>切分策略：中文单字 + 相邻双字（二元组），英文数字按词。双字是关键——
     * 只用单字的话「退货」和「退款」的向量会非常像，加上双字能区分开。
     */
    private float[] vectorize(String text) {
        float[] vector = new float[dimensions];
        if (text == null || text.isBlank()) {
            return vector;
        }
        String normalized = text.toLowerCase(Locale.ROOT);

        // 1) 按非中文/非字母数字切成片段
        StringBuilder word = new StringBuilder();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (isCjk(c)) {
                flush(word, tokens);
                tokens.add(String.valueOf(c));
                if (i + 1 < normalized.length() && isCjk(normalized.charAt(i + 1))) {
                    tokens.add(normalized.substring(i, i + 2));   // 二元组
                }
            } else if (Character.isLetterOrDigit(c)) {
                word.append(c);
            } else {
                flush(word, tokens);
            }
        }
        flush(word, tokens);

        // 2) 哈希累加 + 3) 归一化
        for (String token : tokens) {
            vector[Math.floorMod(token.hashCode(), dimensions)] += 1.0f;
        }
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        if (norm > 0) {
            float scale = (float) (1.0 / Math.sqrt(norm));
            for (int i = 0; i < vector.length; i++) {
                vector[i] *= scale;
            }
        }
        return vector;
    }

    private void flush(StringBuilder word, List<String> tokens) {
        if (word.length() > 0) {
            tokens.add(word.toString());
            word.setLength(0);
        }
    }

    private boolean isCjk(char c) {
        return c >= 0x4E00 && c <= 0x9FFF;
    }
}
