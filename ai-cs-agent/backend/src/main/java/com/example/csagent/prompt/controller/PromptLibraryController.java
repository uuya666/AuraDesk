package com.example.csagent.prompt.controller;

import com.example.csagent.common.R;
import com.example.csagent.prompt.dto.PromptRenderRequest;
import com.example.csagent.prompt.dto.PromptSaveRequest;
import com.example.csagent.prompt.service.PromptLibraryService;
import com.example.csagent.prompt.vo.PromptRenderVO;
import com.example.csagent.prompt.vo.PromptSceneVO;
import com.example.csagent.prompt.vo.PromptTemplateVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 提示词库接口。
 *
 * <p>「取用」走 GET 列表 + 试渲染；「维护」走 POST/PUT/归档。
 * 删除做成归档（{@code POST /{id}/archive}），避免历史会话引用到一条不存在的模板。
 */
@Tag(name = "13. 提示词库", description = "提示词模板的查询、试渲染、维护与版本递增")
@RestController
@RequestMapping("/api/prompts")
public class PromptLibraryController {

    private final PromptLibraryService promptLibraryService;

    public PromptLibraryController(PromptLibraryService promptLibraryService) {
        this.promptLibraryService = promptLibraryService;
    }

    @Operation(summary = "提示词列表", description = "默认只返回已发布模板；status=ALL 连草稿与归档一起返回，供后台管理页")
    @GetMapping
    public R<List<PromptTemplateVO>> list(@RequestParam(name = "scene", required = false) String scene,
                                          @RequestParam(name = "keyword", required = false) String keyword,
                                          @RequestParam(name = "status", required = false) String status) {
        return R.ok(promptLibraryService.list(scene, keyword, status));
    }

    @Operation(summary = "场景分组", description = "前端筛选标签用：场景标识、中文名与该场景模板数；all=true 连空场景一起返回")
    @GetMapping("/scenes")
    public R<List<PromptSceneVO>> scenes(@RequestParam(name = "all", required = false, defaultValue = "false") boolean all) {
        return R.ok(promptLibraryService.scenes(all));
    }

    @Operation(summary = "智能体取当前模板", description = "按场景与渠道取排序最靠前的已发布模板；没有返回 null，调用方回落到内置提示词")
    @GetMapping("/resolve")
    public R<PromptTemplateVO> resolve(@RequestParam("agentId") String agentId,
                                       @RequestParam(name = "channel", required = false) String channel) {
        return R.ok(promptLibraryService.resolve(agentId, channel));
    }

    @Operation(summary = "提示词详情")
    @GetMapping("/{id}")
    public R<PromptTemplateVO> detail(@PathVariable("id") Long id) {
        return R.ok(promptLibraryService.require(id));
    }

    @Operation(summary = "试渲染", description = "把变量填进正文；缺必填变量时返回 missing 列表，正文里保留 {{name}}")
    @PostMapping("/{id}/render")
    public R<PromptRenderVO> render(@PathVariable("id") Long id,
                                    @RequestBody(required = false) PromptRenderRequest request) {
        Map<String, String> vars = request == null || request.vars() == null ? Map.of() : request.vars();
        return R.ok(promptLibraryService.render(id, vars));
    }

    @Operation(summary = "标记一次套用", description = "输入区每用一次 +1，用来判断哪些模板真有人用")
    @PostMapping("/{id}/use")
    public R<PromptTemplateVO> use(@PathVariable("id") Long id) {
        return R.ok(promptLibraryService.use(id));
    }

    @Operation(summary = "新增提示词")
    @PostMapping
    public R<PromptTemplateVO> create(@Valid @RequestBody PromptSaveRequest request) {
        return R.ok(promptLibraryService.create(request));
    }

    @Operation(summary = "修改提示词", description = "正文变更自动 patch 版本 +1；标识不可改")
    @PutMapping("/{id}")
    public R<PromptTemplateVO> update(@PathVariable("id") Long id,
                                      @Valid @RequestBody PromptSaveRequest request) {
        return R.ok(promptLibraryService.update(id, request));
    }

    @Operation(summary = "归档提示词", description = "保留记录，不再出现在列表里")
    @PostMapping("/{id}/archive")
    public R<Void> archive(@PathVariable("id") Long id) {
        promptLibraryService.archive(id);
        return R.ok();
    }

    @Operation(summary = "删除提示词（兼容别名）", description = "等价于归档，供只支持 DELETE 的调用方使用")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable("id") Long id) {
        promptLibraryService.archive(id);
        return R.ok();
    }
}
