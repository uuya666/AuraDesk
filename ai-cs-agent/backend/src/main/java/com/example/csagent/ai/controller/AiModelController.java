package com.example.csagent.ai.controller;

import com.example.csagent.ai.dto.AiModelSaveRequest;
import com.example.csagent.ai.dto.AiModelTestRequest;
import com.example.csagent.ai.service.AiModelService;
import com.example.csagent.ai.vo.AiModelProfileVO;
import com.example.csagent.ai.vo.AiModelTestVO;
import com.example.csagent.ai.vo.AiProviderVO;
import com.example.csagent.common.R;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "06b. AI 模型配置", description = "OpenAI 兼容供应商 / API Key / 模型名，支持测试连接与热切换")
@RestController
@RequestMapping("/api/ai/models")
public class AiModelController {

    private final AiModelService aiModelService;

    public AiModelController(AiModelService aiModelService) {
        this.aiModelService = aiModelService;
    }

    @Operation(summary = "供应商清单")
    @GetMapping("/providers")
    public R<List<AiProviderVO>> providers() {
        return R.ok(aiModelService.providers());
    }

    @Operation(summary = "已保存的模型配置列表")
    @GetMapping
    public R<List<AiModelProfileVO>> list() {
        return R.ok(aiModelService.list());
    }

    @Operation(summary = "模型配置详情")
    @GetMapping("/{id}")
    public R<AiModelProfileVO> detail(@PathVariable Long id) {
        return R.ok(aiModelService.get(id));
    }

    @Operation(summary = "新增模型配置")
    @PostMapping
    public R<AiModelProfileVO> create(@Valid @RequestBody AiModelSaveRequest request) {
        return R.ok(aiModelService.create(request));
    }

    @Operation(summary = "更新模型配置")
    @PutMapping("/{id}")
    public R<AiModelProfileVO> update(@PathVariable Long id, @Valid @RequestBody AiModelSaveRequest request) {
        return R.ok(aiModelService.update(id, request));
    }

    @Operation(summary = "删除模型配置")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        aiModelService.delete(id);
        return R.ok();
    }

    @Operation(summary = "启用指定模型（热切换）")
    @PostMapping("/{id}/activate")
    public R<AiModelProfileVO> activate(@PathVariable Long id) {
        return R.ok(aiModelService.activate(id));
    }

    @Operation(summary = "测试连接（不落库）")
    @PostMapping("/test")
    public R<AiModelTestVO> test(@Valid @RequestBody AiModelTestRequest request) {
        return R.ok(aiModelService.test(request));
    }
}
