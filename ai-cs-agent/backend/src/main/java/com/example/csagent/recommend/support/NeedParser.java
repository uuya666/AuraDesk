package com.example.csagent.recommend.support;

import com.example.csagent.config.AiConfig;
import com.example.csagent.product.service.ProductCategoryService;
import com.example.csagent.recommend.model.NeedProfile;
import com.example.csagent.recommend.model.ProductNeedDraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 需求解析：把「想给爸妈买个能泡脚的，五百以内，别太大」拆成结构化画像。
 *
 * <p>两条路：
 * <ol>
 *   <li>主路径 LLM 结构化输出（{@code .entity()} 自动生成 JSON Schema 并反序列化）；</li>
 *   <li>兜底规则：预算正则、排除词、分类名反查、属性词典。模型超时/欠费/返回脏 JSON 时，
 *       客户仍然能拿到一个「至少预算和品类对了」的推荐，而不是一句「服务不可用」。</li>
 * </ol>
 *
 * <p>刻意不复用客服对话的 ChatClient：那条链路挂着多轮记忆与工具，
 * 推荐解析是「一次性、无状态、不许调工具」的任务，混在一起会互相污染。
 */
@Component
public class NeedParser {

    private static final Logger log = LoggerFactory.getLogger(NeedParser.class);

    private static final String PARSE_PROMPT = """
            你是电商导购的需求解析器。把客户的一句话拆成结构化字段，供后续向量检索使用。

            规则：
            1. 只提取客户明确说过的内容。客户说「想买耳机」就只填 category=耳机，
               不要补「降噪」「无线」「续航长」——补出来的词会让推荐结果偏离客户本意。
            2. category 用一个通用品类词（耳机 / 咖啡机 / 电热水壶 / 手环 / 净化器 / 杯子），说不清就留空字符串。
            3. keywords 是客户原话里最能代表需求的 2~5 个词，不要重复 category。
            4. requirements 只放「必须满足」的硬要求（降噪、4L、能预约、便携、静音）。
            5. excludes 放客户明确排斥的（不要太大、不要塑料的、不要白色）。
            6. budgetMin / budgetMax 单位是元，只填数字。「五百以内」→ budgetMax=500；
               「1000 到 1500」→ budgetMin=1000、budgetMax=1500；客户没提预算就返回 null。
               中文数字要换成阿拉伯数字。
            7. scene 是使用场景或人群（办公室 / 卧室 / 宿舍 / 通勤 / 出差 / 送长辈 / 学生）。
            8. 只输出结构化结果，不要解释，不要 markdown，不要额外文字。
            """;

    /** 属性词典：规则兜底时用来抓「硬要求」，覆盖店内商品的常见卖点 */
    private static final List<String> ATTRIBUTE_WORDS = List.of(
            "降噪", "无线", "蓝牙", "便携", "轻便", "静音", "防水", "快充", "长续航", "续航",
            "大容量", "保温", "控温", "恒温", "预约", "自动", "智能", "净化", "加热", "可拆洗",
            "不粘", "省电", "静音", "高颜值", "小巧", "大功率", "高压", "泵压", "可折叠");

    /** 场景词典：拼检索串时补一点上下文，提升「送长辈」这类抽象需求的召回 */
    private static final List<String> SCENE_WORDS = List.of(
            "办公室", "卧室", "客厅", "厨房", "宿舍", "通勤", "出差", "旅行", "户外", "家用",
            "送长辈", "送人", "送礼", "学生", "老人", "爸妈", "孩子", "婴儿");

    private static final Pattern RANGE = Pattern.compile(
            "(\\d{2,6})\\s*(?:元|块)?\\s*[-~到至]\\s*(\\d{2,6})\\s*(?:元|块)?");

    private static final Pattern MAX_BY_SUFFIX = Pattern.compile(
            "(\\d{2,6})\\s*(?:元|块钱|块|人民币)?\\s*(?:以内|以下|之内|左右|内)");

    private static final Pattern MAX_BY_PREFIX = Pattern.compile(
            "(?:预算|价格|不超过|最多|顶多|控制在|低于|少于)\\s*(\\d{2,6})");

    private static final Pattern MONEY = Pattern.compile("(\\d{2,6})\\s*(?:元|块钱|块)");

    private static final Pattern EXCLUDE = Pattern.compile(
            "(?:不要|不需要|别|除了|排除|不带|拒绝|不喜欢)\\s*([^，。；、,.;\\s]{1,8})");

    private final ChatClient needClient;
    private final ProductCategoryService categoryService;

    public NeedParser(ChatClient.Builder builder,
                      SafeGuardAdvisor safeGuardAdvisor,
                      ProductCategoryService categoryService) {
        // 只挂敏感词闸门：解析输入同样不该放行违规内容；不挂记忆与工具
        this.needClient = builder.defaultAdvisors(safeGuardAdvisor).build();
        this.categoryService = categoryService;
    }

    /**
     * 解析客户原话。
     *
     * @return 永远非 null；模型不可用时返回 {@code source=RULE} 的画像
     */
    public NeedProfile parse(String message) {
        NeedProfile rule = parseByRule(message);
        try {
            ProductNeedDraft draft = needClient.prompt()
                    .system(PARSE_PROMPT)
                    .user(message)
                    .call()
                    .entity(ProductNeedDraft.class);
            if (draft == null) {
                log.warn("需求解析返回空结果，退回规则解析");
                return rule;
            }
            NeedProfile merged = merge(draft, rule);
            // 模型什么都没解析出来，但规则抓到了预算/品类：以规则为准，别把有用信息丢了
            if (merged.isEmpty() && !rule.isEmpty()) {
                log.info("模型未解析出有效字段，改用规则结果：{}", rule.summary());
                return rule;
            }
            return merged;
        } catch (Exception e) {
            log.warn("需求解析失败，退回规则解析：{}", e.getMessage());
            return rule;
        }
    }

    /** 模型结果为主，规则补齐模型漏掉的预算/品类（模型经常忽略中文数字预算） */
    private NeedProfile merge(ProductNeedDraft draft, NeedProfile rule) {
        String category = hasText(draft.category()) ? draft.category().trim() : rule.category();
        BigDecimal min = draft.budgetMin() != null ? draft.budgetMin() : rule.budgetMin();
        BigDecimal max = draft.budgetMax() != null ? draft.budgetMax() : rule.budgetMax();
        if (max != null && min != null && min.compareTo(max) > 0) {
            // 模型把「1000 到 1500」写反了，按大小纠正
            BigDecimal tmp = min;
            min = max;
            max = tmp;
        }
        List<String> keywords = draft.keywords() != null && !draft.keywords().isEmpty()
                ? draft.keywords() : rule.keywords();
        List<String> requirements = draft.requirements() != null && !draft.requirements().isEmpty()
                ? draft.requirements() : rule.requirements();
        List<String> excludes = draft.excludes() != null && !draft.excludes().isEmpty()
                ? draft.excludes() : rule.excludes();
        String scene = hasText(draft.scene()) ? draft.scene().trim() : rule.scene();
        return new NeedProfile(category, keywords, requirements, excludes, min, max, scene,
                NeedProfile.SOURCE_LLM);
    }

    // ---------------- 规则解析 ----------------

    private NeedProfile parseByRule(String message) {
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            return new NeedProfile("", List.of(), List.of(), List.of(), null, null, "",
                    NeedProfile.SOURCE_RULE);
        }

        BigDecimal min = null;
        BigDecimal max = null;

        Matcher range = RANGE.matcher(text);
        if (range.find()) {
            min = new BigDecimal(range.group(1));
            max = new BigDecimal(range.group(2));
            if (min.compareTo(max) > 0) {
                BigDecimal tmp = min;
                min = max;
                max = tmp;
            }
        } else {
            Matcher suffix = MAX_BY_SUFFIX.matcher(text);
            if (suffix.find()) {
                max = new BigDecimal(suffix.group(1));
            }
            Matcher prefix = MAX_BY_PREFIX.matcher(text);
            if (max == null && prefix.find()) {
                max = new BigDecimal(prefix.group(1));
            }
            if (max == null) {
                Matcher money = MONEY.matcher(text);
                if (money.find()) {
                    // 「500 块的耳机」这类没有「以内」的，按预算上限处理更合理
                    max = new BigDecimal(money.group(1));
                }
            }
        }

        List<String> excludes = new ArrayList<>();
        Matcher exclude = EXCLUDE.matcher(text);
        while (exclude.find()) {
            excludes.add(stripNoise(exclude.group(1)));
        }

        String category = detectCategory(text);
        List<String> requirements = ATTRIBUTE_WORDS.stream().filter(text::contains).distinct().toList();
        String scene = SCENE_WORDS.stream().filter(text::contains).findFirst().orElse("");

        // 关键词：品类必留，再补两个属性词，够向量检索用
        List<String> keywords = new ArrayList<>();
        if (!category.isBlank()) {
            keywords.add(category);
        }
        requirements.stream().limit(2).forEach(keywords::add);

        return new NeedProfile(category, keywords, requirements, excludes, min, max, scene,
                NeedProfile.SOURCE_RULE);
    }

    /**
     * 品类识别：拿分类树里的节点名去原话里匹配，取最长命中。
     *
     * <p>比维护一份商品词表靠谱——分类是运营在后台维护的，新增一类自动就能认。
     */
    private String detectCategory(String text) {
        Map<Long, String> paths = categoryService.pathMap();
        LinkedHashSet<String> names = new LinkedHashSet<>();
        paths.values().forEach(path -> {
            for (String node : path.split("/")) {
                String name = node.trim();
                // 「料理小家电」这类太长的不适合当检索词
                if (name.length() >= 2 && name.length() <= 8) {
                    names.add(name);
                }
            }
        });
        return names.stream()
                .filter(text::contains)
                .max(Comparator.comparingInt(String::length))
                .orElse("");
    }

    private static String stripNoise(String value) {
        return value.replaceAll("^(太|很|那么|这么)", "").trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
