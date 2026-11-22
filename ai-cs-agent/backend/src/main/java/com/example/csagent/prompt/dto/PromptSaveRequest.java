package com.example.csagent.prompt.dto;

import com.example.csagent.prompt.vo.PromptVariableVO;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增 / 修改提示词。
 *
 * <p>{@code promptKey} 只在新增时生效：已发布的标识不允许改，否则前端引用与路由绑定会断。
 */
public record PromptSaveRequest(
        @Size(max = 64, message = "标识最长 64 个字符") String promptKey,
        @NotBlank(message = "名称不能为空") @Size(max = 64, message = "名称最长 64 个字符") String name,
        @NotBlank(message = "场景不能为空") @Size(max = 32, message = "场景最长 32 个字符") String scene,
        @Size(max = 16, message = "渠道最长 16 个字符") String channel,
        @Size(max = 200, message = "说明最长 200 个字符") String description,
        @NotBlank(message = "正文不能为空") String content,
        List<PromptVariableVO> variables,
        @Size(max = 500, message = "输出要求最长 500 个字符") String outputSpec,
        @Size(max = 500, message = "约束条件最长 500 个字符") String constraints,
        @Size(max = 16, message = "版本号最长 16 个字符") String version,
        @Size(max = 16, message = "状态最长 16 个字符") String status,
        Integer sortNo,
        @Size(max = 200, message = "改动说明最长 200 个字符") String changeNote) {
}
