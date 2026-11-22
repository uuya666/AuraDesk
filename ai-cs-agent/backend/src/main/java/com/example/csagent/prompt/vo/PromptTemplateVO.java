package com.example.csagent.prompt.vo;

import java.util.List;

/**
 * 提示词模板出参。列表与详情共用，字段全给，前端不用再请求一次。
 */
public record PromptTemplateVO(
        Long id,
        String promptKey,
        String name,
        String scene,
        String sceneLabel,
        String channel,
        String description,
        String content,
        String outputSpec,
        String constraints,
        String version,
        String status,
        Integer sortNo,
        Integer useCount,
        List<PromptVariableVO> variables) {
}
