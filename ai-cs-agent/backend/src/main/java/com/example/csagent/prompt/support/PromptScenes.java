package com.example.csagent.prompt.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 场景字典：提示词归到哪个智能体，就按这里的 key 存。
 *
 * <p>顺序也是前端筛选标签的顺序——把常用的放前面，别按字母排。
 */
public final class PromptScenes {

    public static final String PRODUCT_ADVISOR = "product-advisor";
    public static final String PRODUCT_ORDER = "product-order";
    public static final String KNOWLEDGE_QA = "knowledge-qa";
    public static final String SALES_REPORT = "sales-report";
    public static final String CHAT = "chat";
    public static final String ROUTER = "router";

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put(PRODUCT_ADVISOR, "商品推荐");
        LABELS.put(PRODUCT_ORDER, "商品购买");
        LABELS.put(KNOWLEDGE_QA, "知识问答");
        LABELS.put(SALES_REPORT, "售货报表");
        LABELS.put(CHAT, "通用对话");
        LABELS.put(ROUTER, "意图路由");
    }

    private PromptScenes() {
    }

    public static Map<String, String> labels() {
        return Map.copyOf(LABELS);
    }

    public static List<String> order() {
        return List.copyOf(LABELS.keySet());
    }

    /** 未知场景原样返回，别把自定义的显示成空白 */
    public static String label(String scene) {
        return LABELS.getOrDefault(scene, scene == null ? "" : scene);
    }

    public static boolean known(String scene) {
        return LABELS.containsKey(scene);
    }
}
