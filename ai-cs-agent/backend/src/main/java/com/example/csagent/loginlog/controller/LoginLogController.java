package com.example.csagent.loginlog.controller;

import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.loginlog.service.LoginLogService;
import com.example.csagent.loginlog.vo.LoginLogStatsVO;
import com.example.csagent.loginlog.vo.LoginLogVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录日志查询：只读接口，没有任何写入/删除入口。
 *
 * <p>写入由 {@code AuthController} 在登录、退出时完成——登录日志如果允许业务端上报，
 * 就等于「客户端说啥记啥」，失去审计价值。
 */
@Tag(name = "登录日志", description = "登录、退出审计：谁在什么时候从哪里登入、成功与否、失败原因")
@RestController
@RequestMapping("/api/login-logs")
public class LoginLogController {

    private final LoginLogService loginLogService;

    public LoginLogController(LoginLogService loginLogService) {
        this.loginLogService = loginLogService;
    }

    @Operation(summary = "登录日志分页",
            description = "支持动作（LOGIN/LOGOUT）/ 结果 / 关键词（账号、姓名、IP、失败原因）/ 日期范围筛选；按时间倒序")
    @GetMapping
    public R<PageResult<LoginLogVO>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "action", required = false) String action,
            @RequestParam(name = "success", required = false) Integer success,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        return R.ok(loginLogService.page(pageNum, pageSize, action, success, keyword, from, to));
    }

    @Operation(summary = "登录日志统计", description = "总量 / 今日记录 / 今日失败 / 今日登录人数")
    @GetMapping("/stats")
    public R<LoginLogStatsVO> stats() {
        return R.ok(loginLogService.stats());
    }
}
