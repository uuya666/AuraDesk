package com.example.csagent.prompt.vo;

import java.util.List;

/**
 * 渲染结果。
 *
 * <p>缺必填变量时<b>不抛异常</b>：返回已经填好的部分，缺的位置保留 {{name}}，
 * {@code missing} 列出缺哪些。前端据此禁用「发送」，也方便做「边填边预览」。
 *
 * @param promptId  模板 id
 * @param promptKey 模板唯一标识
 * @param name      模板名
 * @param version   版本
 * @param text      渲染后的正文
 * @param missing   缺失的必填变量名，空数组表示可以直接用
 */
public record PromptRenderVO(Long promptId, String promptKey, String name, String version,
                             String text, List<String> missing) {
}
