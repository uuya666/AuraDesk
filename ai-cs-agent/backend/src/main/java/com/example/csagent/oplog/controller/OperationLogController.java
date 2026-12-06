package com.example.csagent.oplog.controller;

import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.oplog.service.OperationLogService;
import com.example.csagent.oplog.vo.OperationLogStatsVO;
import com.example.csagent.oplog.vo.OperationLogVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作日志查询：只读接口，没有任何写入/删除入口。
 *
 * <p>写入由 {@code OpLogAspect} 在业务方法执行时自动完成，前端不需要（也不能）手工上报，
 * 否则日志就成了「客户端说啥记啥」，失去审计价值。
 */
@Tag(name = "操作日志", description = "客服操作监控：谁在什么时候做了什么、结果与耗时")
@RestController
@RequestMapping("/api/operation-logs")
public class OperationLogController {

    private final OperationLogService operationLogService;

    public OperationLogController(OperationLogService operationLogService) {
        this.operationLogService = operationLogService;
    }

    @Operation(summary = "操作日志分页",
            description = "支持模块 / 动作 / 结果 / 关键词（操作人、参数、路径、IP）/ 日期范围筛选；按时间倒序")
    @GetMapping
    public R<PageResult<OperationLogVO>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "module", required = false) String module,
            @RequestParam(name = "action", required = false) String action,
            @RequestParam(name = "success", required = false) Integer success,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        return R.ok(operationLogService.page(pageNum, pageSize, module, action, success, keyword, from, to));
    }

    @Operation(summary = "日志统计", description = "总量 / 今日 / 失败数 / 今日操作人数")
    @GetMapping("/stats")
    public R<OperationLogStatsVO> stats() {
        return R.ok(operationLogService.stats());
    }
}
