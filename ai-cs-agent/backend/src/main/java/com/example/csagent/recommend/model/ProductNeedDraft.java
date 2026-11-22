package com.example.csagent.recommend.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.math.BigDecimal;
import java.util.List;

/**
 * 需求解析结果，直接作为 LLM 的结构化输出类型。
 *
 * <p>字段全部用包装类型 / 集合：模型完全可能返回 null，也可能是空数组，
 * 下游一律按「null 等于没提」处理，不能假设模型会乖乖填全。
 *
 * <p>提示词里明确要求「只提取客户说过的内容」，因为模型有个常见毛病：
 * 客户说「想买耳机」，它会顺手补上「降噪、无线、续航长」，把偏好当成事实。
 * 多出来的词会直接抬高匹配度，推荐结果就成了模型想象力的产物。
 */
public record ProductNeedDraft(

        @JsonPropertyDescription("客户想买的商品品类，如「咖啡机」「耳机」「电热水壶」；说不清就返回空字符串，不要猜")
        String category,

        @JsonPropertyDescription("客户原话里的核心需求词，2~5 个，必须来自原话，不要补充客户没说的卖点")
        List<String> keywords,

        @JsonPropertyDescription("客户明确要求必须满足的属性，如「降噪」「4L」「便携」「能预约」；没提就返回空数组")
        List<String> requirements,

        @JsonPropertyDescription("客户明确排斥的属性或词，如「不要太大」「不要塑料的」；没有就返回空数组")
        List<String> excludes,

        @JsonPropertyDescription("预算下限（单位：元，只要数字）。客户只说上限时返回 null，不要编")
        BigDecimal budgetMin,

        @JsonPropertyDescription("预算上限（单位：元，只要数字）。客户说「五百以内」就返回 500，没说返回 null")
        BigDecimal budgetMax,

        @JsonPropertyDescription("使用场景或人群，如「办公室」「送长辈」「宿舍」「通勤」；没有就返回空字符串")
        String scene
) {
}
