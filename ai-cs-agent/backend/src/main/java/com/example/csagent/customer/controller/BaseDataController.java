package com.example.csagent.customer.controller;

import com.example.csagent.common.Dicts;
import com.example.csagent.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 全局数据字典：状态码 → 中文标签，前端下拉与标签统一从这里取。 */
@Tag(name = "05. 基础数据", description = "全局数据字典")
@RestController
@RequestMapping("/api")
public class BaseDataController {

    @Operation(summary = "全局数据字典",
            description = "返回 ticketStatus / ticketCategory / ticketPriority / orderStatus / logisticsStatus / customerLevel / knowledgeCategory / productStatus 八组映射")
    @GetMapping("/dicts")
    public R<Map<String, Map<String, String>>> dicts() {
        return R.ok(Dicts.all());
    }
}
