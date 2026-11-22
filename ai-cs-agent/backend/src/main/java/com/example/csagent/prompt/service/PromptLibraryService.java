package com.example.csagent.prompt.service;

import com.example.csagent.prompt.dto.PromptSaveRequest;
import com.example.csagent.prompt.vo.PromptRenderVO;
import com.example.csagent.prompt.vo.PromptSceneVO;
import com.example.csagent.prompt.vo.PromptTemplateVO;

import java.util.List;
import java.util.Map;

/**
 * 提示词库：模板的增删改查、版本递增与渲染。
 *
 * <p>与智能体的关系：模板按 {@code scene} 归到某个智能体（product-advisor 等），
 * 智能体运行时可调 {@link #resolve} 取到当前应使用的模板；没取到就用自己的内置提示词，
 * 库挂了客服也不能哑掉。
 */
public interface PromptLibraryService {

    /**
     * 模板列表：可按场景、关键词、状态筛。
     *
     * <p>{@code status} 为空按「已发布」处理（输入区只看得到上线的）；
     * 传 {@code ALL} 表示不限状态，后台管理页用它把草稿、归档一起捞出来。
     */
    List<PromptTemplateVO> list(String scene, String keyword, String status);

    /**
     * 场景分组与数量，供前端做标签。
     *
     * @param includeEmpty true 时把「暂无模板」的已知场景也带上（后台下拉框要固定选项），
     *                     输入区传 false，免得出现一排空标签
     */
    List<PromptSceneVO> scenes(boolean includeEmpty);

    PromptTemplateVO require(Long id);

    PromptTemplateVO create(PromptSaveRequest request);

    /** 改内容自动升版本（patch +1）；标识不可改 */
    PromptTemplateVO update(Long id, PromptSaveRequest request);

    /** 归档而不是物理删除：历史消息里可能引用过 */
    void archive(Long id);

    /** 试渲染：缺必填变量时返回 missing，不抛异常 */
    PromptRenderVO render(Long id, Map<String, String> vars);

    /** 被套用一次，计数 +1 */
    PromptTemplateVO use(Long id);

    /** 智能体取当前模板：channel 精确匹配优先，其次 all */
    PromptTemplateVO resolve(String agentId, String channel);
}
