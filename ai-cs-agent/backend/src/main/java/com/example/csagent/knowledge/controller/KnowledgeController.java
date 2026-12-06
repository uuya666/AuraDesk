package com.example.csagent.knowledge.controller;

import com.example.csagent.common.R;
import com.example.csagent.knowledge.dto.KnowledgeSaveRequest;
import com.example.csagent.knowledge.entity.KnowledgeArticle;
import com.example.csagent.knowledge.service.KnowledgeService;
import com.example.csagent.oplog.support.OpLog;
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

/** 知识库管理接口。 */
@Tag(name = "03. 知识库", description = "知识库文章增删改查（AI 回答的事实来源）")
@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @Operation(summary = "知识库列表", description = "支持关键词与分类筛选，按更新时间倒序")
    @GetMapping
    public R<List<KnowledgeArticle>> list(@RequestParam(name = "keyword", required = false) String keyword,
                                          @RequestParam(name = "category", required = false) String category) {
        return R.ok(knowledgeService.list(keyword, category));
    }

    @Operation(summary = "知识库详情")
    @GetMapping("/{id}")
    public R<KnowledgeArticle> detail(@PathVariable("id") Long id) {
        return R.ok(knowledgeService.require(id));
    }

    @Operation(summary = "新增知识库文章")
    @OpLog(module = "KNOWLEDGE", action = "CREATE")
    @PostMapping
    public R<KnowledgeArticle> create(@Valid @RequestBody KnowledgeSaveRequest request) {
        return R.ok(knowledgeService.create(request));
    }

    @Operation(summary = "修改知识库文章")
    @PutMapping("/{id}")
    @OpLog(module = "KNOWLEDGE", action = "UPDATE")
    public R<KnowledgeArticle> update(@PathVariable("id") Long id,
                                      @Valid @RequestBody KnowledgeSaveRequest request) {
        return R.ok(knowledgeService.update(id, request));
    }

    @Operation(summary = "删除知识库文章")
    @DeleteMapping("/{id}")
    @OpLog(module = "KNOWLEDGE", action = "DELETE")
    public R<Void> delete(@PathVariable("id") Long id) {
        knowledgeService.delete(id);
        return R.ok();
    }
}
